package com.toha.lens;
import java.util.*;
import java.util.regex.*;

/** Exact, conservative expressions; never substitute ambiguous individual words. */
public final class Glossary {
 static final Map<String,String> GENERAL=new LinkedHashMap<>(), GAME=new LinkedHashMap<>();
 static {
  add(GENERAL,"no cap","серьёзно","fr fr","реально, без шуток","my bad","мой косяк","take your time","не торопись","break a leg","ни пуха ни пера","piece of cake","проще простого","spill the tea","рассказывай сплетни","under the weather","плохо себя чувствовать","it's not my cup of tea","это не моё","i'm just kidding","я просто шучу","you nailed it","ты отлично справился","i got you","я тебя понял / прикрою","let him cook","дай ему сделать своё дело","that hits different","это ощущается совсем иначе","that's fire","это огонь","no worries","без проблем","sounds good","договорились","long story short","короче говоря","on the house","за счёт заведения","out of the blue","совершенно неожиданно","not gonna lie","честно говоря","i'm down","я за","that's a wrap","на этом всё","hold your horses","не спеши","you do you","делай как считаешь нужным","what's up","как дела?","it's raining cats and dogs","льёт как из ведра");
  add(GAME,"gg wp","хорошая игра, отлично сыграно","gg ez","легчайшая победа (насмешка)","nt","хорошая попытка","afk","отошёл от клавиатуры","gl hf","удачи и приятной игры","wp","хорошо сыграно","go mid","иди на мид","push mid","пушим мид","don't feed","не фиди","stop feeding","хватит фидить","get rekt","получи! (тебя разгромили)","skill issue","проблема в скилле (насмешка)","nerf this","понерфите это!","buyback ready","байбэк готов","save buyback","береги байбэк","rosh up","Рошан возродился","nice clutch","отличный клатч","one tap","вантап / убийство одним выстрелом","low hp","мало здоровья","full buy","полный закуп","eco round","эко-раунд","no mana","нет маны","out of position","не на позиции","pull creeps","отведи крипов","last hit","добивай крипа","ward here","поставь вард здесь","missing mid","мидер пропал","smoke gank","ганг под смоком","focus support","фокусите саппорта","don't tilt","не тильтуй","that's cracked","это жёстко, очень круто");
 }
 static {
  add(GENERAL,"game changer","серьёзный прорыв","don't get your hopes up","не обольщайся","get your hopes up","питать надежды","just yet","пока ещё","cut to the chase","перейди к сути","hit the sack","отправиться спать","beat around the bush","ходить вокруг да около","give it a shot","попробуй","take it with a grain of salt","отнесись скептически","on the same page","понимать друг друга","pull yourself together","возьми себя в руки","keep me posted","держи меня в курсе","i'm cooked","мне конец","we're cooked","нам конец","i'm dead","я умираю со смеху (в разговорном контексте)","based","база","lowkey","если честно / немного","highkey","откровенно / реально","sus","подозрительный","that's wild","это жесть","touch grass","оторвись от интернета","goated","легендарный","cooked","всё пропало (по контексту)");
  add(GAME,"the enemy mid is missing","вражеский мидер пропал","enemy mid missing","вражеский мидер пропал","mid missing","мидер пропал","that clutch was insane","это был безумный клатч","clutch","клатч","buyback","байбэк","feed","фидить","feeding","фид","mid","мид","midlaner","мидер","gank","ганг","creeps","крипы","creep","крип","respawn","возрождение","cooldown","кулдаун","last hit","ластхит","high ground","хайграунд","low ground","лоуграунд","carry","керри","support","саппорт","offlane","оффлейн","teamfight","тимфайт","smoke","смок","ward","вард","ult","ульта","ultimate","ультимейт","roshan","Рошан","rosh","Рошан","griefing","грифинг","tilted","в тильте","tilt","тильт","nerf","нерф","buff","бафф","stun","стан","aggro","агр","1v1","один на один","noob","нуб","ace","эйс","eco","эко","rotate","перетягивайся","retake","ретейк","peek","пикнуть","one shot","ваншот","headshot","хедшот","rush b","рашь B","plant the bomb","ставь бомбу","defuse","дефьюз","nice try","хорошая попытка","gg","хорошая игра","wp","хорошо сыграно","smoked into our jungle","зашли под смоком в наш лес","smoked into","зашли под смоком в","smoked","зашли под смоком","ganked the carry","ганганули керри","ganked","ганганули","our jungle","наш лес","jungle","лес","keeps feeding","продолжает фидить","support keeps feeding","саппорт продолжает фидить","he's tilted","он тильтует");
 }
 /** Translate complete unambiguous clauses only; never splice guesses into grammar. */
 public static String exactClauses(String x,boolean game){
  String single=exact(x,game);if(single!=null)return single;
  String[] clauses=x.trim().split("(?<=[.!?;,])\\s+");
  if(clauses.length<2)return null;StringBuilder out=new StringBuilder();
  for(String c:clauses){String ru=exact(c,game);if(ru==null)return null;if(out.length()>0)out.append(" ");out.append(ru);char last=c.charAt(c.length()-1);if(".!?;,".indexOf(last)>=0&&!ru.matches(".*[.!?;,$]$"))out.append(last);}
  String result=out.toString();return result.isEmpty()?result:Character.toUpperCase(result.charAt(0))+result.substring(1);
 }
 static void add(Map<String,String> m,String... s){for(int i=0;i<s.length;i+=2)m.put(s[i],s[i+1]);}
 public static String norm(String x){return x.toLowerCase(Locale.ROOT).replace('’','\'').replaceAll("^[\\s\\p{Punct}]+|[\\s\\p{Punct}]+$","").replaceAll("\\s+"," ");}
 public static String exact(String x,boolean game){String n=norm(x);return game&&GAME.containsKey(n)?GAME.get(n):GENERAL.get(n);}
 public static String hints(String x,boolean game){
  String n=norm(x);List<String> out=new ArrayList<>();Map<String,String> all=new LinkedHashMap<>(GENERAL);if(game)all.putAll(GAME);List<Map.Entry<String,String>> entries=new ArrayList<>(all.entrySet());entries.sort((a,b)->Integer.compare(b.getKey().length(),a.getKey().length()));boolean[] occupied=new boolean[n.length()];
  for(Map.Entry<String,String> e:entries){Matcher m=Pattern.compile("(?<![a-z])"+Pattern.quote(e.getKey())+"(?![a-z])").matcher(n);
   while(m.find()){boolean overlap=false;for(int i=m.start();i<m.end();i++)if(occupied[i]){overlap=true;break;}if(overlap)continue;for(int i=m.start();i<m.end();i++)occupied[i]=true;String value=e.getValue().split(" / |; ")[0];out.add(e.getKey()+" translates to "+value);break;}
   if(out.size()>=4)break;
  }return String.join("\n",out);
 }
}
