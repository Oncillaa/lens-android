package com.toha.lens;
import java.util.*;
public final class QualityGuard {
 public static boolean plausible(String source,String ru){
   if(ru==null||ru.trim().isEmpty()||!ru.matches("(?s).*[А-Яа-яЁё].*"))return false;
   if(ru.length()>Math.max(100,source.length()*2.9+45))return false;
   String[] words=ru.toLowerCase(Locale.ROOT).replaceAll("[^а-яёa-z0-9 ]"," ").trim().split("\\s+");
   String[] input=source.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]"," ").trim().split("\\s+");
   if(words.length>Math.max(12,input.length*2.5+8))return false;
   Set<String> triples=new HashSet<>();int repeat=0;
   for(int i=0;i+2<words.length;i++){String triple=words[i]+" "+words[i+1]+" "+words[i+2];if(!triples.add(triple))repeat++;}
   Set<String> original=new HashSet<>();boolean inputRepeats=false;for(int i=0;i+2<input.length;i++){if(!original.add(input[i]+" "+input[i+1]+" "+input[i+2]))inputRepeats=true;}return repeat==0 || (inputRepeats && repeat<Math.max(2,words.length/8));
 }
}
