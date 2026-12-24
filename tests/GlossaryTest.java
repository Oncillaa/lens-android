import com.toha.lens.Glossary;
public class GlossaryTest {
 public static void main(String[] args) {
  check("мой косяк", Glossary.exact("My bad!",false));
  check("хорошая игра, отлично сыграно", Glossary.exact("GG WP",true));
  check(null,Glossary.exact("GG WP",false));
  check(null,Glossary.exact("The cap is blue",true));
  check(null,Glossary.exact("I bought a new phone",false));
  if(!Glossary.hints("Not gonna lie, that's fire.",true).contains("that's fire"))throw new AssertionError("hint");
  System.out.println("6 glossary checks passed");
 }
 static void check(String a,String b){if(!java.util.Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
}
