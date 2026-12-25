package study.ilmai.mobile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Exact server-compatible choices. Never substitutes a high-school grade for a younger learner. */
final class StudentProfileSetup {
    private StudentProfileSetup() {}
    static final class Choice {
        final String label, mode, value;
        Choice(String label,String mode,String value){this.label=label;this.mode=mode;this.value=value;}
    }
    static List<Choice> choices(boolean canSelectNotEnrolled){
        List<Choice> choices=new ArrayList<>();
        choices.add(new Choice("Choose class","",""));
        if(canSelectNotEnrolled)choices.add(new Choice("Not in school yet","early","NOT_ENROLLED"));
        choices.add(new Choice("Preschool / Playgroup","early","PRESCHOOL"));
        choices.add(new Choice("Nursery","early","NURSERY"));
        choices.add(new Choice("Kindergarten / KG / Prep","early","KG"));
        for(int grade=1;grade<=8;grade++)choices.add(new Choice("Grade "+grade,"early","GRADE_"+grade));
        for(int grade=9;grade<=12;grade++)choices.add(new Choice("Grade "+grade,"grade","GRADE_"+grade));
        choices.add(new Choice("O Level","grade","O_LEVEL"));
        choices.add(new Choice("A Level","grade","A_LEVEL"));
        choices.add(new Choice("University / Degree program","university",""));
        return choices;
    }
    static boolean hasAccess(String role,String serverStatus){
        // Non-students use their own role-specific tools; students require an
        // explicit server decision (including legacy staff membership exemption).
        return "student".equals(role) ? "complete".equals(serverStatus) : Arrays.asList("parent","teacher","principal","admin").contains(role);
    }
    static boolean validGender(String value){return Arrays.asList("girl","boy").contains(value);}
}
