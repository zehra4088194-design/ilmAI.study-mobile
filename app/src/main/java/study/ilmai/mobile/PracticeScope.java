package study.ilmai.mobile;

/** Use an explicit server-authorized scope, never infer Smart approval from a Full row. */
final class PracticeScope {
    private PracticeScope(){}
    static boolean isFull(String scope){return "full".equals(scope);}
    static String select(String requested,boolean full,boolean smart){
        if("smart".equals(requested)&&smart)return "smart";
        if("full".equals(requested)&&full)return "full";
        return full?"full":smart?"smart":"";
    }
    static String saved(String scope){return isFull(scope)?"full":"smart";}
    static String bookField(String scope){return isFull(scope)?"fullBookId":"syllabusBookId";}
    static String chaptersField(String scope){return isFull(scope)?"fullChapterIds":"syllabusChapterIds";}
    static String catalog(String scope,boolean teacher,String book){
        return "syllabus?scope="+saved(scope)+(teacher?"&teacher=1":"")+(book==null?"&chaptersOnly=1":"&bookId="+StudyApi.enc(book));
    }
}
