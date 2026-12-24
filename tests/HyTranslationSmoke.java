import com.toha.college.LocalAi;
import com.toha.lens.Glossary;
import java.util.concurrent.atomic.AtomicBoolean;
public class HyTranslationSmoke {
 public static void main(String[] args)throws Exception{
  if(!LocalAi.supported())throw new AssertionError("Native lib not loaded");
  String[] ex={"It's on the house.","The update is a game changer, but don't get your hopes up just yet.","The enemy mid is missing. Save buyback; don't feed.","No cap, that clutch was insane.","Your subscription renews on January 14 for $9.99. You can cancel any time.","Please don't unplug the device while the update is installing. ||| Connection lost. Try again.","They smoked into our jungle and ganked the carry.","He's tilted because the support keeps feeding."};
  for(int i=0;i<ex.length;i++){
   String en=ex[i];boolean game=i==2||i==3||i>=6;
   long start=System.nanoTime();AtomicBoolean c=new AtomicBoolean(); final long[] first={0};
   String direct=Glossary.exactClauses(en,game);
   if(direct!=null){System.out.printf("%s%n%s%nGlossary %.3fs%n%n",en,direct,(System.nanoTime()-start)/1e9);continue;}
   String hint=Glossary.hints(en,game);
   String prompt=(hint.isEmpty()?"":"Reference these translations if appropriate:\n"+hint+"\n\n")+"Translate the following text into Russian. Only output the translated result, without additional explanation. Preserve the exact number and position of ||| delimiters. "+(game?"Use natural Russian video game terminology and slang. ":"Use natural Russian, preserving the original meaning and idioms. ")+"\n\n"+en;
   String out=LocalAi.generate(args[0],"",prompt,128,2048,4,c,t->{if(first[0]==0)first[0]=System.nanoTime();});
   System.out.printf("%s%n%s%nFirst %.2fs / total %.2fs%n%n",en,out,(first[0]-start)/1e9,(System.nanoTime()-start)/1e9);
   if(out.trim().isEmpty()||!out.matches("(?s).*[А-Яа-яЁё].*"))throw new AssertionError("Not Russian: "+out);
  }
  LocalAi.release();
 }
}
