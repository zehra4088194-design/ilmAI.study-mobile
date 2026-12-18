import { NextRequest } from 'next/server';
import {authenticateMobile, inMobileContext, mobileJson} from '@/lib/supabase/mobile-context';
import {smartSyllabusEnabled} from '@/lib/syllabus/policy';
import {z} from 'zod';
export const runtime='nodejs';
export const dynamic='force-dynamic';
export const maxDuration=120;

// Fixed handler map. No URLs, account IDs or service credentials are delegated by this dispatcher.
const handlers:Record<string,(r: NextRequest)=>Promise<Response>>={
  'POST career': async r => (await import('@/app/api/career/generate/route')).POST(r),
  'POST live-manage': async r => (await import('@/lib/supabase/mobile-live')).manageLiveClass(r),
  'POST live-token': async r => (await import('@/app/api/live-class/token/route')).POST(r),
  'POST live-chat': async r => (await import('@/app/api/live-class/chat/route')).POST(r),
  'POST live-hand': async r => (await import('@/app/api/live-class/hand/route')).POST(r),
  'POST live-grant': async r => (await import('@/app/api/live-class/hand-grant/route')).POST(r),
  'POST live-attendance': async r => (await import('@/app/api/live-class/attendance/route')).POST(r),
  'POST generate': async r => {
    const {generateMobilePaper}=await import('@/lib/supabase/mobile-paper');
    return generateMobilePaper(r);
  },
  'POST classroom': async r => (await import('@/lib/supabase/mobile-class')).classroom(r),
  'POST assignment': async r => {
    const data=await r.json();
    const form=new FormData();
    for(const key of ['kind','assignmentId','text'])form.append(key,String(data[key]??''));
    return (await import('@/app/api/institution/assignment-submit/route')).POST(new NextRequest(r.url,{method:'POST',body:form}));
  },
  "POST document" : async r => (await import("@/app/api/resources/content/route")).POST(r),
  'GET syllabus': async r => (await import('@/app/api/syllabus/route')).GET(r),
  'POST share': async r => (await import('@/app/api/teacher/tests/share/route')).POST(r),
  'GET papers': async r => (await import('@/app/api/teacher/tests/history/route')).GET(r),
  'GET chats': async r => (await import('@/app/api/student-chat/requests/route')).GET(),
  'GET messages': async r => (await import('@/app/api/student-chat/messages/route')).GET(r),
  'GET family': async r => (await import('@/app/api/parent/messages/route')).GET(r),
  'GET homework': async r => (await import('@/app/api/student/todays-homework/route')).GET(r),
  'GET doubts': async r => (await import('@/app/api/doubts/route')).GET(r),
  'GET student-applications': async r => (await import('@/app/api/student-applications/route')).GET(),
  'GET directory': async r => (await import('@/app/api/school-admin/directory/search/route')).GET(r),
  'POST ensure': async r => (await import('@/app/api/auth/ensure-profile/route')).POST(),
  'POST delete-request': async r => (await import('@/app/api/auth/delete-account/request/route')).POST(r),
  'POST delete-confirm': async r => (await import('@/app/api/auth/delete-account/confirm/route')).POST(r),
  'POST syllabus': async r => (await import('@/app/api/syllabus/route')).POST(r),
  'POST essay': async r => (await import('@/app/api/ai/essay-writer/route')).POST(r),
  'POST rewrite': async r => (await import('@/app/api/ai/humanizer/route')).POST(r),
  'POST cards': async r => (await import('@/app/api/ai/flashcards/route')).POST(r),
  'POST routine': async r => (await import('@/app/api/ai/routine/route')).POST(r),
  'POST project': async r => (await import('@/app/api/ai/project-builder/route')).POST(r),
  'POST university': async r => (await import('@/app/api/ai/university/route')).POST(r),
  'POST summary': async r => (await import('@/app/api/ai/summarize/route')).POST(r),
  'POST image': async r => (await import('@/app/api/image/generate/route')).POST(r),
  'POST scan': async r => (await import('@/app/api/vision/scan/route')).POST(r),
  'POST buddy-invite': async r => (await import('@/app/api/study-buddy/generate-invite/route')).POST(),
  'POST buddy-accept': async r => (await import('@/app/api/study-buddy/accept-invite/route')).POST(r),
  'POST family-invite': async r => (await import('@/app/api/parent/generate-invite/route')).POST(),
  'POST family-accept': async r => (await import('@/app/api/parent/accept-invite/route')).POST(r),
  'POST family-goal': async r => (await import('@/app/api/parent/family-goals/route')).POST(r),
  'POST family': async r => (await import('@/app/api/parent/messages/route')).POST(r),
  'POST messages': async r => (await import('@/app/api/student-chat/messages/route')).POST(r),
  'POST chats': async r => (await import('@/app/api/student-chat/requests/route')).POST(r),
  'POST doubts': async r => (await import('@/app/api/doubts/route')).POST(r),
  'POST student-applications': async r => (await import('@/app/api/student-applications/route')).POST(r),
  'POST teacher': async r => (await import('@/app/api/teacher/ai/route')).POST(r),
  'POST quran': async r => (await import('@/app/api/quran/practice/route')).POST(r),
  'PATCH chats': async r => (await import('@/app/api/student-chat/requests/route')).PATCH(r),
  'GET paper': async r => (await import('@/app/api/teacher/tests/[id]/route')).GET(r,{params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
};
type Context={params:Promise<{tool:string}>};
async function dispatch(req:NextRequest, context:Context) {
  try {
    const {tool}=await context.params;
    const handler=handlers[req.method+' '+tool];
    if(!handler)return mobileJson({error:'Unsupported operation'},404);
    if(req.headers.has('cookie'))return mobileJson({error:'Mobile bearer session required'},400);
    const ctx=await authenticateMobile(req);
    if(!ctx || ctx.user.is_anonymous)return mobileJson({error:'Login required'},401);
    if((tool==='share'||tool==='papers'||tool==='paper'||tool==='syllabus')&&!smartSyllabusEnabled())return mobileJson({error:'Smart Syllabus unavailable'},409);
    if(req.method!=='GET'){
      const type=req.headers.get('content-type')||'';
      if(!(tool==='scan'?type.startsWith('multipart/form-data'):type.startsWith('application/json')))
        return mobileJson({error:'Unsupported format'},415);
      const limit=tool==='scan'?8*1024*1024:512*1024;
      const length=Number(req.headers.get('content-length'));
      if(!Number.isSafeInteger(length)||length<1||length>limit)return mobileJson({error:'Payload size invalid'},413);
    }
    if(tool==='family-invite'){
      const {data:p,error}=await ctx.client.from('profiles').select('role').eq('id',ctx.user.id).single();
      if(error||p?.role!=='parent')return mobileJson({error:'Sign in with a parent profile.'},403);
    }
    const response=await inMobileContext(ctx,()=>handler(req));
    if(response.status>=300&&response.status<400)return mobileJson({error:'Complete account setup on Study first.'},403);
    return new Response(response.body,{status:response.status,headers:{
      'Cache-Control':'private, no-store','Content-Type':response.headers.get('Content-Type')||'application/json',
    }});
  }catch{return mobileJson({error:'Study service unavailable. Check your profile and try again.'},503);}
}
export const GET=dispatch;
export const POST=dispatch;
export const PATCH=dispatch;
