import 'server-only';
import {z} from 'zod';
import {randomInt} from 'node:crypto';
import {getTeacherClassroomLimit,getTeacherUsage,getTeacherStudentLimit} from '@/lib/teacher/capacity';
import {createServiceClient} from './service';
import {currentMobileClient,mobileJson} from './mobile-context';

const tier=(value:unknown):'FREE'|'PRO'|'ELITE'=>value==='ELITE'||value==='PRO'?value:'FREE';
const uuid=z.string().uuid();
const name=z.string().trim().min(1).max(120);
const text=z.string().trim().min(1).max(12000);
const input=z.discriminatedUnion('action',[
 z.object({action:z.literal('create'),name}),
 z.object({action:z.literal('join'),code:z.string().trim().min(5).max(20).regex(/^[a-z0-9]+$/i)}),
 z.object({action:z.literal('assignment'),classId:uuid,title:name,body:text,marks:z.number().int().positive().max(1000)}),
 z.object({action:z.literal('attend'),classId:uuid,studentId:uuid,status:z.enum(['present','absent','late']),day:z.string().regex(/^\d{4}-\d\d-\d\d$/)}),
 z.object({action:z.literal('grade'),classId:uuid,assignment:uuid,submission:uuid,marks:z.number().nonnegative().max(1000),feedback:z.string().max(4000)}),
 z.object({action:z.literal('submit'),classId:uuid,assignment:uuid,body:text}),
]);
export async function classroom(req:Request){
 const c=currentMobileClient();
 if(!c)return mobileJson({error:'Sign in first.'},401);
 const {data:{user}}=await c.auth.getUser();
 const allowed=input.safeParse(await req.json());
 if(!user||!allowed.success)return mobileJson({error:'Check your classroom details.'},400);
 const b=allowed.data;
 const fail=()=>mobileJson({error:'Class or permission unavailable.'},403);
 const saved=(row:{data:unknown;error:unknown})=>row.error||!row.data?mobileJson({error:'Nothing saved. Please refresh.'},409):mobileJson({ok:true});
 const {data:p}=await c.from('profiles').select('role,subscription_tier').eq('id',user.id).maybeSingle();
 if(!p)return fail();
 if(b.action==='create'){
   if(!['admin','teacher'].includes(String(p.role)))return fail();
   const cap=await getTeacherClassroomLimit(tier(p.subscription_tier));
   if(cap!==null&&(await getTeacherUsage(user.id)).classrooms>=cap)return mobileJson({error:'Classroom limit reached.'},409);
   const code=randomInt(36**6).toString(36).toUpperCase().padStart(6,'0');
   return saved(await c.from('teacher_classes').insert({teacher_id:user.id,name:b.name,join_code:code}).select('id').single());
 }
 if(b.action==='join'){
   if(p.role!=='student')return fail();
   const {data:klass}=await c.from('teacher_classes').select('id,teacher_id').eq('join_code',b.code.toUpperCase()).single();
   if(!klass)return fail();
   const service=createServiceClient() as any;
   const {data:teacher}=await service.from('profiles').select('subscription_tier').eq('id',klass.teacher_id).single();
   if(!teacher)return fail();
   const cap=await getTeacherStudentLimit(tier(teacher.subscription_tier));
   const {data:existing}=await service.from('class_enrollments').select('id,teacher_classes!inner(teacher_id)').eq('teacher_classes.teacher_id',klass.teacher_id).eq('student_id',user.id).limit(1);
   if(!existing||(!existing.length&&cap!==null&&(await getTeacherUsage(klass.teacher_id)).students>=cap))
     return mobileJson({error:'Class capacity unavailable.'},409);
   return saved(await service.from('class_enrollments').upsert({class_id:klass.id,student_id:user.id},{onConflict:'class_id,student_id'}).select('id').single());
 }
 if(b.action==='submit'){
   const {data:e}=await c.from('class_enrollments').select('id').eq('class_id',b.classId).eq('student_id',user.id).single();
   const {data:t}=await c.from('class_assignments').select('id,due_date').eq('class_id',b.classId).eq('id',b.assignment).single();
   if(!e||!t)return fail();
   if(t.due_date&&Date.now()>Date.parse(t.due_date.length===10?t.due_date+'T23:59:59+05:00':t.due_date))return mobileJson({error:'The assignment deadline has passed.'},409);
   return saved(await c.from('assignment_submissions').insert({assignment_id:b.assignment,student_id:user.id,submission_text:b.body}).select('id').single());
 }
 if(!['teacher','admin'].includes(String(p.role)))return fail();
 const {data:mine}=await c.from('teacher_classes').select('id').eq('teacher_id',user.id).eq('id',b.classId).single();
 if(!mine)return fail();
 if(b.action==='attend'){
   const {data:e}=await c.from('class_enrollments').select('id').eq('class_id',b.classId).eq('student_id',b.studentId).single();
   if(!e)return fail();
   return saved(await c.from('class_attendance').upsert({class_id:b.classId,student_id:b.studentId,marked_by:user.id,status:b.status,session_date:b.day},{onConflict:'class_id,student_id,session_date'}).select('id').single());
 }
 if(b.action==='grade'){
   const {data:t}=await c.from('class_assignments').select('id,max_marks').eq('class_id',b.classId).eq('id',b.assignment).single();
   if(!t||b.marks>(t.max_marks??1000))return fail();
   return saved(await c.from('assignment_submissions').update({marks_awarded:b.marks,feedback:b.feedback,graded_at:new Date().toISOString()}).eq('assignment_id',b.assignment).eq('id',b.submission).select('id').single());
 }
 return saved(await c.from('class_assignments').insert({class_id:b.classId,title:b.title,description:b.body,max_marks:b.marks}).select('id').single());
}
