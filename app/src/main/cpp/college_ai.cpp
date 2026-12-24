#include <jni.h>
#include "llama.h"
#include <algorithm>
#include <array>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <limits>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

namespace {
struct Pending {}; // JVM already has the specific error (OOM or callback exception).
struct Stopped {};

std::string bytes(JNIEnv* env, jbyteArray input) {
    if (!input) throw std::invalid_argument("Нет входных данных.");
    jsize n = env->GetArrayLength(input);
    if (n > 256 * 1024) throw std::invalid_argument("Слишком длинный текст.");
    std::string result(n, '\0');
    if (n) env->GetByteArrayRegion(input, 0, n, reinterpret_cast<jbyte*>(result.data()));
    if (env->ExceptionCheck()) throw Pending{};
    return result;
}

void error(JNIEnv* env, const char* type, const char* message) {
    if (env->ExceptionCheck()) return;
    auto clazz = env->FindClass(type);
    if (clazz) { env->ThrowNew(clazz, message); env->DeleteLocalRef(clazz); }
}

struct Call {
    JNIEnv* const env;
    jobject const sink;  // Local to the Java inference thread; never dereferenced on other threads.
    jmethodID is_stopped, piece;
    const std::thread::id owner = std::this_thread::get_id();
    std::atomic<bool> stop{false};
    std::chrono::steady_clock::time_point next_check{};
    Call(JNIEnv* e, jobject s) : env(e), sink(s) {
        if (!s) throw std::invalid_argument("Не задан получатель результата.");
        auto cls = env->GetObjectClass(s);
        if (!cls) throw Pending{};
        is_stopped = env->GetMethodID(cls,"stopped","()Z");
        if (!is_stopped) { env->DeleteLocalRef(cls); throw Pending{}; }
        piece = env->GetMethodID(cls,"piece","([B)V");
        env->DeleteLocalRef(cls);
        if (!piece) throw Pending{};
    }
    bool cancelled(bool throttle = false) noexcept {
        if (stop.load(std::memory_order_relaxed)) return true;
        if (std::this_thread::get_id() != owner) return false;
        auto now = std::chrono::steady_clock::now();
        if (throttle && now < next_check) return false;
        next_check = now + std::chrono::milliseconds(15);
        bool flag = env->ExceptionCheck() || env->CallBooleanMethod(sink,is_stopped) || env->ExceptionCheck();
        if (flag) stop.store(true,std::memory_order_relaxed);
        return flag;
    }
    void check() {
        if (cancelled()) {
            if (env->ExceptionCheck()) throw Pending{};
            throw Stopped{};
        }
    }
    void send(const char* data, int length) {
        if (!length) return;
        auto arr = env->NewByteArray(length);
        if (!arr) throw Pending{};
        env->SetByteArrayRegion(arr,0,length,reinterpret_cast<const jbyte*>(data));
        if (!env->ExceptionCheck()) env->CallVoidMethod(sink,piece,arr);
        env->DeleteLocalRef(arr);
        if (env->ExceptionCheck()) throw Pending{};
    }
    static bool progress(float, void* data) noexcept { return !static_cast<Call*>(data)->cancelled(true); }
    static bool abort(void* data) noexcept { return static_cast<Call*>(data)->cancelled(true); }
};

using Model = std::unique_ptr<llama_model, decltype(&llama_model_free)>;
using Context = std::unique_ptr<llama_context, decltype(&llama_free)>;
using Sampler = std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>;
std::once_flag init_once;
std::mutex model_lock;
Model cached_model(nullptr,llama_model_free);
std::string cached_path;

void inference(Call& call, const std::string& path, const std::string& system, const std::string& user,
               int output_len, int context_len, int threads) {
    if (output_len < 1 || output_len > 768 || context_len < 512 || context_len > 4096 || threads < 1 || threads > 6)
        throw std::invalid_argument("Неверные параметры генерации.");
    std::call_once(init_once, []() {
        llama_log_set([](ggml_log_level, const char*, void*){}, nullptr); // No prompts in logs.
        llama_backend_init(); // ggml CPU backend is statically linked and registered.
    });
    call.check();
    std::lock_guard<std::mutex> guard(model_lock);
    if (!cached_model || cached_path != path) {
        cached_model.reset(); cached_path.clear();
        auto mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.use_mmap = true;
        mp.use_mlock = false;
        mp.use_extra_bufts = false;
        mp.progress_callback = Call::progress;
        mp.progress_callback_user_data = &call;
        Model fresh(llama_model_load_from_file(path.c_str(),mp),llama_model_free);
        call.check();
        if (!fresh) throw std::runtime_error("Не удалось открыть модель. Проверь файл и свободную память.");
        cached_model = std::move(fresh); cached_path = path;
    }
    const auto* vocab = llama_model_get_vocab(cached_model.get());
    const char* tmpl = llama_model_chat_template(cached_model.get(),nullptr);
    if (!vocab || !tmpl) throw std::runtime_error("В модели нет поддерживаемого шаблона диалога.");
    bool hy = path.find("Hy-MT3") != std::string::npos;
    std::vector<char> prompt;
    int pn = 0;
    if (hy) {
        // Exact tokenizer.chat_template from Tencent Hy-MT3-1.8B-GGUF. No system message.
        std::string rendered = "<｜hy_begin▁of▁sentence｜><｜hy_User｜>" + user + "<｜hy_Assistant｜>";
        prompt.assign(rendered.begin(),rendered.end()); pn=prompt.size();
    } else {
        const std::array<llama_chat_message,2> messages{{{"system",system.c_str()}, {"user",user.c_str()}}};
        prompt.resize(system.size()+user.size()+256);
        pn = llama_chat_apply_template(tmpl,messages.data(),messages.size(),true,prompt.data(),static_cast<int>(prompt.size()));
        if (pn > static_cast<int>(prompt.size())) {
            prompt.resize(pn+1);
            pn = llama_chat_apply_template(tmpl,messages.data(),messages.size(),true,prompt.data(),static_cast<int>(prompt.size()));
        }
    }
    if (pn <= 0 || static_cast<size_t>(pn) > prompt.size()) throw std::runtime_error("Не удалось подготовить диалог.");
    context_len = std::min(context_len, llama_model_n_ctx_train(cached_model.get()));
    int room = context_len-output_len;
    if (room < 1) throw std::runtime_error("Недостаточно места для ответа. Уменьши его длину.");
    std::vector<llama_token> prompt_tokens(room);
    int nt = llama_tokenize(vocab,prompt.data(),pn,prompt_tokens.data(),room,!hy,true);
    if (nt < 0) throw std::runtime_error("Текст не помещается в память диалога. Раздели его на части.");
    if (!nt) throw std::runtime_error("Пустой запрос.");
    prompt_tokens.resize(nt);
    call.check();
    auto cp = llama_context_default_params();
    cp.n_ctx = context_len;
    cp.n_batch = 128;
    cp.n_ubatch = 64;
    cp.n_threads = cp.n_threads_batch = threads;
    cp.n_seq_max = 1;
    cp.offload_kqv = false;
    cp.op_offload = false;
    cp.no_perf = true;
    cp.abort_callback = Call::abort;
    cp.abort_callback_data = &call;
    Context ctx(llama_init_from_model(cached_model.get(),cp), llama_free);
    call.check();
    if (!ctx) throw std::runtime_error("Не хватает памяти. Закрой другие приложения или выбери лёгкую модель.");
    auto sp = llama_sampler_chain_default_params();
    sp.no_perf = true;
    Sampler sampler(llama_sampler_chain_init(sp),llama_sampler_free);
    if (!sampler) throw std::bad_alloc();
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_penalties(64,hy?1.05f:1.08f,0.0f,0.0f));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_k(hy?20:32));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_top_p(hy?0.6f:0.85f,1));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_temp(hy?0.3f:0.35f));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    auto decode = [&](llama_token* token, int n) {
        call.check();
        int rc = llama_decode(ctx.get(),llama_batch_get_one(token,n));
        call.check();
        if (rc != 0) throw std::runtime_error("Не удалось продолжить ответ. Попробуй более короткий вопрос.");
    };
    for (int i=0;i<nt;) {
        const int n=std::min(64,nt-i);
        decode(prompt_tokens.data()+i,n);
        i+=n;
    }
    std::vector<char> buffer(256);
    for (int i=0;i<output_len;++i) {
        call.check();
        auto token=llama_sampler_sample(sampler.get(),ctx.get(),-1); // also calls accept
        if (llama_vocab_is_eog(vocab,token)) break;
        int n=llama_token_to_piece(vocab,token,buffer.data(),static_cast<int>(buffer.size()),0,false);
        if (n<0 && n > -65536) {
            buffer.resize(static_cast<size_t>(-n));
            n=llama_token_to_piece(vocab,token,buffer.data(),static_cast<int>(buffer.size()),0,false);
        }
        if (n<0 || static_cast<size_t>(n)>buffer.size()) throw std::runtime_error("Ошибка чтения ответа.");
        call.send(buffer.data(),n);
        if (i+1<output_len) decode(&token,1);
    }
}
} // namespace

extern "C" JNIEXPORT void JNICALL Java_com_toha_college_LocalAi_run(
    JNIEnv* e, jclass, jbyteArray path, jbyteArray system, jbyteArray user,
    jint maxTokens, jint context, jint threads, jobject sink) {
    try {
        Call call(e,sink);
        inference(call,bytes(e,path),bytes(e,system),bytes(e,user),maxTokens,context,threads);
    } catch (const Pending&) { /* preserve pending Java exception */ }
      catch (const Stopped&) { error(e,"java/util/concurrent/CancellationException","Остановлено."); }
      catch (const std::bad_alloc&) { error(e,"java/lang/IllegalStateException","Недостаточно памяти. Попробуй лёгкую модель."); }
      catch (const std::invalid_argument& ex) { error(e,"java/lang/IllegalArgumentException",ex.what()); }
      catch (const std::runtime_error& ex) { error(e,"java/lang/IllegalStateException",ex.what()); }
      catch (...) { error(e,"java/lang/IllegalStateException","Не удалось запустить локальную модель."); }
}

extern "C" JNIEXPORT void JNICALL Java_com_toha_college_LocalAi_releaseNative(JNIEnv*,jclass) { std::lock_guard<std::mutex> guard(model_lock); cached_model.reset(); cached_path.clear(); }
