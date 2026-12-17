package study.ilmai.mobile;

import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.MainActivity.*;

final class Vault {
    final MainActivity a;
    final StudyApi api;
    Vault(MainActivity host){a=host;api=a.api;}
    File folder(String owner){return new File(a.getNoBackupFilesDir(),UUID.fromString(owner).toString());}
    void wipe(){
        File[] files=folder(a.owner).listFiles();if(files!=null)for(File f:files)f.delete();
        folder(a.owner).delete();api.store.wipe(a.owner);
    }
    void publicFiles(){
        a.page("Read a PDF","Choose a PDF already on your device.");
        a.btn("Open PDF",()->a.pick("application/pdf",u->a.task(()->{
            File f=File.createTempFile("local-reader",".pdf",a.getCacheDir());
            try(InputStream in=a.getContentResolver().openInputStream(u);FileOutputStream out=new FileOutputStream(f)){
                byte[] b=new byte[16384];int n,total=0;
                if(in==null)throw new IOException("File unavailable");
                while((n=in.read(b))!=-1){total+=n;if(total>160*1024*1024)throw new IOException("PDF exceeds 160 MB.");out.write(b,0,n);}
            }catch(Exception e){f.delete();throw e;}return f;
        },f->show(f,"Local PDF",true))));
    }
    void library(int offset,String needle){catalog("library",offset,needle,"");}
    void past(int offset){catalog("past-paper",offset,"","");}
    String filters(){
        String board=str(a.profile,"board",""),grade=str(a.profile,"grade_level","");
        String b=board.isEmpty()?"":"or(board.is.null,board.eq."+enc(board)+")";
        String g=grade.isEmpty()?"":"or(grade_level.is.null,grade_level.eq."+enc(grade)+")";
        if(!b.isEmpty()&&!g.isEmpty())return "&and=("+b+","+g+")";
        if(!b.isEmpty()||!g.isEmpty())return "&or="+(b+g).substring(2);
        return "";
    }
    void catalog(String kind,int offset,String needle,String chapter){
        boolean book="library".equals(kind);
        a.page(book?"Library":"Past papers","Page "+(1+offset/30)+"    ·    Your class and board");
        a.pair("Downloads",()->a.push(this::offline),"Local PDF",()->a.push(this::publicFiles));
        if(book){
            EditText query=a.field("Search titles",needle,1);
            a.link("Find resources",()->a.replace(()->catalog(kind,0,val(query),chapter)));
        }
        String search=needle.replaceAll("[*%_?,]"," ").trim();
        String q=book?"select=id,title,resource_type,subject_id,chapter_id&order=created_at.desc"+filters()+
            (chapter.isEmpty()?"":"&chapter_id=eq."+enc(chapter))+(search.isEmpty()?"":"&title=ilike.*"+enc(search)+"*"):
            "select=id,subject_id,year,paper_type,board,grade_level,subjects(name)&is_verified=eq.true&order=year.desc"+filters();
        a.task(()->api.rows(book?"library_resources":"past_papers",q+"&offset="+offset+"&limit=31"),items->{
            if(items.length()==0)a.note("No matching resources were returned.");
            for(int i=0;i<Math.min(30,items.length());i++){
                JSONObject item=row(items,i);String title=book?str(item,"title","Resource"):str(item.optJSONObject("subjects"),"name","Exam")+"   "+item.optString("year");
                a.card(title,book?item.optString("resource_type"):item.optString("paper_type"),()->a.push(()->request(kind,item.optString("id"),title)));
            }
            if(offset>0)a.link("Previous",()->a.replace(()->catalog(kind,offset-30,needle,chapter)));
            if(items.length()>30)a.btn("Next page",()->a.replace(()->catalog(kind,offset+30,needle,chapter)));
        });
    }
    void request(String kind,String id,String title){
        a.page(title,"Protected Study document");
        a.btn("Read PDF",()->load(kind,id,title,false));
        a.link("Save for offline reading",()->load(kind,id,title,true));
        a.note("Offline saves use your Study plan. Documents stay in private app storage on this device.");
    }
    void load(String kind,String id,String title,boolean offline){
        String uid=a.owner;File dir=folder(uid);
        JSONObject body=obj("kind",kind,"id",id,"mode",a.dark?"dark":"light","purpose",offline?"offline":"reader");
        a.task(()->{
            if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Storage unavailable.");
            File file=File.createTempFile("study-",".pdf",offline?dir:a.getCacheDir());api.document(body,file);return file;
        },file->{
            if(!offline){show(file,title,true);return;}
            JSONArray index=a.saved("downloads");index.put(obj("file",file.getName(),"title",title));a.save("downloads",index.toString());a.toast("Available offline");
        });
    }
    void offline(){
        a.page("Downloads","Private to this account");
        JSONArray saved=a.saved("downloads");if(saved.length()==0)a.note("No saved PDFs.");
        for(int i=0;i<saved.length();i++){
            final int index=i;JSONObject item=row(saved,i);String name=item.optString("file");if(!name.matches("study-[0-9]+\\.pdf"))continue;
            File f=new File(folder(a.owner),name);
            a.card(item.optString("title"),"Read on this device",()->show(f,item.optString("title"),false));
            a.link("Remove download",()->a.confirm("Remove PDF?","Only this download will be removed.","Remove",()->{
                if(f.exists()&&!f.delete()){a.toast("Could not remove this file.");return;}
                saved.remove(index);a.save("downloads",saved.toString());offline();
            }));
        }
    }
    void show(File f,String title,boolean temp){
        if(!f.isFile()){a.toast("Download this document again.");return;}
        a.push(()->{
            a.page(title,"PDF reader");
            try{
                ParcelFileDescriptor fd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer render;
                try{render=new PdfRenderer(fd);}catch(Exception e){fd.close();throw e;}
                class Reader {
                    int pos,zoom=1;Bitmap current;ImageView image=new ImageView(a);
                    TextView info=a.text("",14,a.muted,true);
                    void page(int index){
                        if(index<0||index>=render.getPageCount()||a.busy)return;
                        int width=Math.min(2300,a.getResources().getDisplayMetrics().widthPixels*zoom);
                        a.task(()->{
                            synchronized(render){
                                try(PdfRenderer.Page pg=render.openPage(index)){
                                    int height=Math.max(1,Math.min(3800,(int)((double)pg.getHeight()*width/pg.getWidth())));
                                    Bitmap bm=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);bm.eraseColor(Color.WHITE);
                                    pg.render(bm,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);return bm;
                                }
                            }
                        },bitmap->{pos=index;image.setImageBitmap(bitmap);if(current!=null)current.recycle();current=bitmap;info.setText("Page "+(pos+1)+" of "+render.getPageCount());a.scroll.scrollTo(0,0);});
                    }
                }
                Reader r=new Reader();a.pair("‹ Previous",()->r.page(r.pos-1),"Next ›",()->r.page(r.pos+1));a.put(r.info);
                a.link("Toggle zoom",()->{r.zoom=3-r.zoom;r.page(r.pos);});
                HorizontalScrollView h=new HorizontalScrollView(a);h.addView(r.image);a.put(h);
                a.release=()->{a.work.execute(()->{synchronized(render){render.close();}if(temp)f.delete();});};r.page(0);
            }catch(Exception e){if(temp)f.delete();a.error(e);}
        });
    }
    void subjects(){
        a.page("Textbook reading","Choose a subject");
        String g=str(a.profile,"grade_level",""),b=str(a.profile,"board","");
        String q="select=id,name&is_active=eq.true&order=name"+(g.isEmpty()?"":"&grade_levels=cs."+enc("{"+g+"}"))+(b.isEmpty()?"":"&boards=cs."+enc("{"+b+"}"));
        a.task(()->api.rows("subjects",q),list->{
            if(list.length()==0)a.note("No matching active subjects.");
            for(int i=0;i<list.length();i++){JSONObject s=row(list,i);a.card(s.optString("name"),"Read chapters and watch lectures",()->a.push(()->chapters(s)));}});
    }
    void chapters(JSONObject subject){
        a.page(subject.optString("name"),"Chapters");
        a.task(()->api.rows("chapters","select=id,name,boards,grade_levels&is_active=eq.true&order=order_index&subject_id=eq."+enc(subject.optString("id"))),items->{
            for(int i=0;i<items.length();i++){
                JSONObject c=row(items,i);
                if(!matches(array(c,"boards"),str(a.profile,"board",""))||!matches(array(c,"grade_levels"),str(a.profile,"grade_level","")))continue;
                a.card(c.optString("name"),"Reading and lectures",()->a.push(()->chapter(c)));
            }
            if(a.body.getChildCount()==0)a.note("No chapters available.");
        });
    }
    static boolean matches(JSONArray values,String query){
        if(values.length()==0||query.isEmpty())return true;
        for(int i=0;i<values.length();i++)if(query.equals(values.optString(i)))return true;return false;
    }
    void chapter(JSONObject c){
        String id=enc(c.optString("id"));a.page(c.optString("name"),"Chapter materials");
        a.btn("Open resources",()->a.push(()->catalog("library",0,"",c.optString("id"))));
        a.task(()->api.rows("topics","select=name,content&is_active=eq.true&order=order_index&chapter_id=eq."+id),list->{
            for(int i=0;i<list.length();i++){
                JSONObject t=row(list,i);a.card(t.optString("name"),"Read topic",()->a.push(()->{
                    a.page(t.optString("name"),"Topic");String body=str(t,"content","No text supplied yet.");a.note(body);a.link("Save to revision",()->a.tools.bookmark(body));
                }));
            }
            a.section("Lectures");
            a.task(()->api.rows("lectures","select=title,youtube_url&order=order_index&chapter_id=eq."+id),v->{
                if(v.length()==0)a.note("No lectures for this chapter.");
                for(int i=0;i<v.length();i++){JSONObject l=row(v,i);a.card(l.optString("title"),"Watch on YouTube",()->a.external(l.optString("youtube_url")));}
            });
        });
    }
}
