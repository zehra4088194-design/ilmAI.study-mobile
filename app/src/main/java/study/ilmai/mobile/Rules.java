package study.ilmai.mobile;

import java.util.*;

final class Rules {
    private Rules(){}
    static boolean fresh(String uid,String owner,String tier,boolean allowed,long verified,long now) {
        return uid!=null && uid.matches("(?i)[\\da-f]{8}(?:-[\\da-f]{4}){3}-[\\da-f]{12}") &&
            uid.equals(owner) && "FREE".equals(tier) && allowed && verified>0 &&
            verified<=now && now-verified<10000;
    }
    // PostgREST return=representation defaults to * unless a response projection is supplied.
    // The private profile phone and link-code columns must stay unavailable to raw clients.
    static String profileWriteFilter(String expectedId,String signedInId) {
        if(expectedId==null || !expectedId.equals(signedInId) ||
                !expectedId.matches("(?i)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}"))
            throw new IllegalArgumentException("Account changed.");
        return "id=eq."+expectedId+"&select=id";
    }
    static boolean matchesQuery(String content,String query){
        String hay=content.toLowerCase(Locale.ROOT);
        for(String part:query.trim().toLowerCase(Locale.ROOT).split("\\s+"))if(!hay.contains(part))return false;
        return true;
    }
    static int count(String input,int max) {
        try {int n=Integer.parseInt(input.trim()); if(n>=0 && n<=max)return n;}catch(NumberFormatException ignored){}
        throw new IllegalArgumentException("Enter a whole number between 0 and "+max+".");
    }
    static boolean supports(String scheme,String host,String path) {
        return "study.ilmai.mobile".equals(scheme)&&"auth".equals(host)&&"/callback".equals(path);
    }
    static String fileName(String owner,String key) {
        if(owner==null || owner.isEmpty() || !key.matches("[a-zA-Z0-9_\\-]+"))throw new IllegalArgumentException();
        return owner+"."+key;
    }
    static String forPrint(String question,String[] options,String solution,boolean key) {
        StringBuilder b=new StringBuilder(question);
        for(int i=0;i<options.length;i++)b.append("\n    ").append((char)('A'+i)).append(")  ").append(options[i]);
        if(key)b.append("\nAnswer   ").append(solution.isEmpty()?"Teacher review":solution);
        return b.toString();
    }
    static int adaptiveCount(int score,int total,int available) {
        if(total<=0||available<1)return 0;
        int accuracy=percent(Math.max(0,score),total);
        return Math.min(available,accuracy<50?3:accuracy<80?5:10);
    }
    static int interval(int previous,boolean correct) {return correct?Math.max(1,Math.min(90,previous*2)):0;}
    static int percent(int n,int d){return d>0?Math.round(100f*n/d):0;}
}
