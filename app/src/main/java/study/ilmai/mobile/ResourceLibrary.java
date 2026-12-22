package study.ilmai.mobile;

import org.json.*;
import static study.ilmai.mobile.StudyApi.*;

final class ResourceLibrary {
    private final MainActivity a;
    private final boolean university;
    private final String prefix;

    ResourceLibrary(MainActivity host, boolean university) {
        a = host;
        this.university = university;
        prefix = university ? "university_" : "class_library_";
    }

    void home() {
        a.page(university ? "University Hub" : "Class Library", university ? "Choose a degree program" : "Choose your class");
        String table = university ? "university_degree_programs" : "class_library_classes";
        a.task(() -> a.api.rows(table,"select=id,name&is_active=eq.true&order=sort_order,name"), rows -> {
            if (rows.length()==0) a.note("No courses available yet.");
            for (int i=0;i<rows.length();i++) {
                JSONObject course = row(rows,i);
                a.link(course.optString("name"),()->a.push(()->{
                    if (university) years(course);
                    else subjects(course);
                }));
            }
        });
    }

    private void years(JSONObject course) {
        a.page(course.optString("name"),"Choose a year");
        a.task(()->a.api.rows("university_program_years","select=id,label,year_number&order=sort_order&program_id=eq."+enc(course.optString("id"))),years->{
            if (years.length()==0) a.note("No years available yet.");
            for (int i=0;i<years.length();i++) {
                JSONObject year = row(years,i);
                a.link(str(year,"label","Year "+year.optInt("year_number")),()->a.push(()->subjects(year)));
            }
        });
    }

    private void subjects(JSONObject course) {
        a.page(str(course,"label",str(course,"name","Subjects")),"Choose a subject");
        String id = enc(course.optString("id"));
        String query = university
            ? "select=subject:university_subjects!inner(id,name)&subject.is_active=eq.true&order=sort_order&program_year_id=eq."+id
            : "select=id,name&is_active=eq.true&order=sort_order,name&class_id=eq."+id;
        a.task(()->a.api.rows(university?"university_program_year_subjects":"class_library_subjects",query),list->{
            if (list.length()==0) a.note("No subjects available yet.");
            for (int i=0;i<list.length();i++) {
                JSONObject subject = university ? row(list,i).getJSONObject("subject") : row(list,i);
                a.link(subject.optString("name"),()->a.push(()->resources(subject)));
            }
        });
    }

    private void resources(JSONObject subject) {
        a.page(subject.optString("name"),"Study resources");
        String filter = "subject_id=eq."+enc(subject.optString("id"));
        a.btn("Practice questions",()->a.push(()->questions(filter,0)));
        a.task(()->a.api.rows(prefix+"subject_resources",filter+"&select=title,url,resource_type&order=sort_order,created_at"),rows->{
            if (rows.length()==0) a.note("No reading materials available yet.");
            for (int i=0;i<rows.length();i++) {
                JSONObject item = row(rows,i);
                a.card(item.optString("title"),item.optString("resource_type").replace('_',' '),()->a.external(item.optString("url")));
            }
        });
    }

    private void questions(String filter,int offset) {
        a.page("Practice questions","Try each question before revealing the answer");
        String query = filter+"&select=text,options,correct_answer,explanation&order=created_at,id&limit=21&offset="+offset;
        a.task(()->a.api.rows(prefix+"questions",query),rows->{
            if (rows.length()==0) a.note("No questions available yet.");
            for (int i=0;i<Math.min(rows.length(),20);i++) {
                JSONObject item = row(rows,i);
                a.section((offset+i+1)+". "+item.optString("text"));
                JSONArray options = array(item,"options");
                for (int j=0;j<options.length();j++) a.note((char)('A'+j)+". "+options.optString(j));
                android.widget.TextView answer = a.text(str(item,"correct_answer","")+"\n"+str(item,"explanation",""),16,a.ink,false);
                answer.setVisibility(android.view.View.GONE);
                a.link("Show / hide answer",()->answer.setVisibility(answer.isShown()?android.view.View.GONE:android.view.View.VISIBLE));
                a.put(answer);
            }
            if (rows.length()>20) a.btn("Next questions",()->a.push(()->questions(filter,offset+20)));
        });
    }
}
