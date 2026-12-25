import { legacyQuestionAccessAllowed } from '@/lib/syllabus/legacy-access';
import { NextRequest } from 'next/server';
import {authenticateMobile, inMobileContext, mobileJson} from '@/lib/supabase/mobile-context';
import {smartSyllabusEnabled} from '@/lib/syllabus/policy';
import {getStudentCompletionState} from '@/lib/supabase/student-profile-completion';
import {z} from 'zod';
export const runtime='nodejs';
export const dynamic='force-dynamic';
export const maxDuration=120;

// Fixed handler map. No URLs, account IDs or service credentials are delegated by this dispatcher.
const handlers:Record<string,(r: NextRequest)=>Promise<Response>>={
  'GET admin-integrations': async () => {
    const {requireAdminUser} = await import('@/lib/admin/auth');
    if (!await requireAdminUser()) return mobileJson({error:'Forbidden'},403);
    const {checkProviders} = await import('@/lib/mobile-providers');
    return mobileJson({checks:await checkProviders()});
  },
  'POST support-email': async r => {
    const {sendSupport} = await import('@/lib/mobile-providers');
    return sendSupport(r);
  },
  'POST career-profile': async r => {
    const input = await r.json();
    const form = new FormData();
    for (const key of ['interests','preferred_city','preferred_university','long_term_goal','learning_style_override','budget_range'])
      form.set(key, String(input[key] ?? ''));
    for (const key of ['analytical','creative','social','practical','leadership','detail_oriented','entrepreneurial','research_minded'])
      form.set(key, String(z.number().int().min(1).max(10).parse(input[key])));
    if (input.study_abroad_interest === true) form.set('study_abroad_interest', 'on');
    const { saveCareerProfile } = await import('@/app/(dashboard)/career/actions');
    const result = await saveCareerProfile(form);
    return mobileJson(result, result.status === 'success' ? 200 : 400);
  },
  'POST quran-token': async r => (await import('@/app/api/quran/token/route')).POST(r),
  'POST quran-attendance': async r => (await import('@/app/api/quran/attendance/route')).POST(r),
  'POST quran-mute': async r => (await import('@/app/api/quran/mute/route')).POST(r),
  'POST quran-lesson': async r => (await import('@/app/api/quran/lesson/route')).POST(r),
  'GET competitions': async () => {
    const {createClient} = await import('@/lib/supabase/server');
    const {getUserInstitutionScope,listPortalCompetitions,getSubjectChampionships,getWeeklyLeagueSummary} = await import('@/lib/competitions/queries');
    const {competitionStatus} = await import('@/lib/competitions/types');
    const client = await createClient();
    const {data:{user}} = await client.auth.getUser();
    if (!user) return mobileJson({error:'Login required'},401);
    const scope = await getUserInstitutionScope(client,user.id);
    const [items,championships,league] = await Promise.all([
      listPortalCompetitions(client,scope),getSubjectChampionships(client),getWeeklyLeagueSummary(client,user.id)
    ]);
    const events = items.map(item=>({
      id:item.id,title:item.title,description:item.description,scope:item.scope,status:competitionStatus(item),
      starts_at:item.starts_at,ends_at:item.ends_at,xp_reward:item.xp_reward,coin_reward:item.coin_reward
    }));
    return mobileJson({events,championships,league,syllabusOnly:smartSyllabusEnabled()&&!(await legacyQuestionAccessAllowed())});
  },
  'POST competition-start': async r => (await import('@/app/api/competitions/[id]/start/route')).POST(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'POST competition-complete': async r => (await import('@/app/api/competitions/[id]/complete/route')).POST(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'GET competition-leaderboard': async r => (await import('@/app/api/competitions/[id]/leaderboard/route')).GET(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'GET quran-groups': async () => {
    const { createClient } = await import('@/lib/supabase/server');
    const { getQuranTeacherContext, getQuranStudentGroups } = await import('@/lib/quran/access');
    const client = await createClient();
    const { data: { user } } = await client.auth.getUser();
    if (!user) return mobileJson({error:'Login required'},401);
    const teacher = await getQuranTeacherContext(client,user.id);
    return mobileJson({groups:teacher?.groups ?? await getQuranStudentGroups(client,user.id)});
  },
  'GET rest': async () => {
    const { createClient } = await import('@/lib/supabase/server');
    const { getPlatformSettings } = await import('@/lib/platform-settings/server');
    const { getPlanFromSettings } = await import('@/lib/platform-settings/shared');
    const { parseR2Uri, getR2SignedUrl } = await import('@/lib/storage/r2');
    const client = await createClient();
    const { data: { user } } = await client.auth.getUser();
    if (!user) return mobileJson({error:'Login required'},401);
    const { data: profile } = await client.from('profiles').select('subscription_tier').eq('id',user.id).single();
    const plan = getPlanFromSettings(await getPlatformSettings(),profile?.subscription_tier || 'FREE');
    if (!plan.access.restPlaylists) return mobileJson({error:'Your plan does not include relaxing sounds.'},403);
    const {data,error} = await client.from('music_playlists').select(
      'name,description,playlist_songs(title,artist,source_type,youtube_video_id,storage_url,order_index,is_active)'
    ).order('order_index');
    if (error) return mobileJson({error:'Playlists unavailable'},503);
    const playlists = await Promise.all((data || []).map(async playlist => {
      const tracks = playlist.playlist_songs.filter(song => song.is_active).sort((a,b)=>a.order_index-b.order_index);
      const songs = await Promise.all(tracks.map(async song => {
        const parsed = song.source_type === 'audio' && song.storage_url ? parseR2Uri(song.storage_url) : null;
        const audio = parsed ? await getR2SignedUrl(parsed.key,undefined,parsed.bucket).catch(()=>null) : null;
        return {title:song.title, artist:song.artist, audio, youtube:song.youtube_video_id};
      }));
      return {name:playlist.name,description:playlist.description,songs};
    }));
    return mobileJson({playlists});
  },
  'POST game-session': async r => (await import('@/app/api/games/session/route')).POST(r),
  'PATCH game-session': async r => (await import('@/app/api/games/session/route')).PATCH(r),
  'GET game-events': async r => (await import('@/app/api/games/events/route')).GET(r),
  'POST game-events': async r => (await import('@/app/api/games/events/route')).POST(r),
  'GET game-question': async r => (await import('@/app/api/games/quiz-question/route')).GET(r),
  'GET diagnostic': async () => (await import('@/app/api/diagnostic/route')).GET(),
  'POST diagnostic': async r => (await import('@/app/api/diagnostic/route')).POST(r),
  'POST career': async r => (await import('@/app/api/career/generate/route')).POST(r),
  'POST insights': async r => (await import('@/app/api/insights/roadmap/route')).POST(r),
  'POST guess': async r => (await import('@/app/api/ai/guess-paper/route')).POST(r),
  'GET guesses': async () => (await import('@/app/api/ai/guess-paper/history/route')).GET(),
  'GET guess': async r => (await import('@/app/api/ai/guess-paper/history/[id]/route')).GET(r, {
    params: Promise.resolve({ id: z.string().uuid().parse(r.nextUrl.searchParams.get('id')) }),
  }),
  'POST avatar': async r => {
    const { itemId, operation } = z.object({
      itemId: z.string().uuid(), operation: z.enum(['purchase', 'equip']),
    }).parse(await r.json());
    const actions = await import('@/app/(dashboard)/avatar/actions');
    const result = operation === 'purchase'
      ? await actions.purchaseAvatarItem(itemId)
      : await actions.equipAvatarItem(itemId);
    return mobileJson(result, result.status === 'success' ? 200 : 400);
  },
  'POST portfolio': async r => {
    const input = await r.json();
    const form = new FormData();
    for (const key of ['headline', 'bio', 'public_slug']) form.set(key, String(input[key] ?? ''));
    if (input.is_public === true) form.set('is_public', 'on');
    const { savePortfolioSettings } = await import('@/app/(dashboard)/portfolio/actions');
    const result = await savePortfolioSettings(form);
    return mobileJson(result, result.status === 'success' ? 200 : 400);
  },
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
  'GET referral-code': async () => (await import('@/app/api/referral/code/route')).GET(),
  'GET linked-accounts': async () => (await import('@/app/api/settings/linked-accounts/route')).GET(),
  'POST linked-accounts': async r => (await import('@/app/api/settings/linked-accounts/route')).POST(r),
  'GET linked-target': async r => (await import('@/app/api/settings/linked-accounts/[id]/route')).GET(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'POST linked-attempt': async r => {
    const success = (await r.clone().json())?.success === true;
    const response = await (await import('@/app/api/settings/linked-accounts/[id]/attempt/route')).POST(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})});
    if (success && response.ok) {
      const {currentMobileClient} = await import('@/lib/supabase/mobile-context');
      const {decodeSessionIdFromJwt,enforceSessionLimit} = await import('@/lib/auth/enforceSessionLimit');
      const user = (await currentMobileClient()?.auth.getUser())?.data.user;
      if (user) await enforceSessionLimit(user.id,decodeSessionIdFromJwt(r.headers.get('authorization')!.slice(7)));
    }
    return response;
  },
  'PATCH admin-chapters': async r => (await import('@/app/api/admin/chapters/[id]/route')).PATCH(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'PATCH admin-topics': async r => (await import('@/app/api/admin/topics/[id]/route')).PATCH(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'PATCH admin-lectures': async r => (await import('@/app/api/admin/lectures/[id]/route')).PATCH(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'PATCH admin-library-resources': async r => (await import('@/app/api/admin/library-resources/[id]/route')).PATCH(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'PATCH admin-past-papers': async r => (await import('@/app/api/admin/past-papers/[id]/route')).PATCH(r, {params:Promise.resolve({id:z.string().uuid().parse(r.nextUrl.searchParams.get('id'))})}),
  'POST admin-music-songs': async r => (await import('@/app/api/admin/music-songs/route')).POST(r),
  'PATCH admin-music-songs': async r => (await import('@/app/api/admin/music-songs/route')).PATCH(r),
  'GET admin-topics': async r => (await import('@/app/api/admin/topics/route')).GET(r),
  'POST admin-topics': async r => (await import('@/app/api/admin/topics/route')).POST(r),
  'GET admin-questions': async () => (await import('@/app/api/admin/questions/route')).GET(),
  'POST admin-questions': async r => (await import('@/app/api/admin/questions/route')).POST(r),
  'GET admin-lectures': async () => (await import('@/app/api/admin/lectures/route')).GET(),
  'POST admin-lectures': async r => (await import('@/app/api/admin/lectures/route')).POST(r),
  'GET admin-past-papers': async () => (await import('@/app/api/admin/past-papers/route')).GET(),
  'POST admin-past-papers': async r => (await import('@/app/api/admin/past-papers/route')).POST(r),
  'GET admin-curriculum-feature': async () => (await import('@/app/api/admin/curriculum-feature/route')).GET(),
  'POST admin-curriculum-feature': async r => (await import('@/app/api/admin/curriculum-feature/route')).POST(r),
  'GET admin-institution-inquiries': async () => (await import('@/app/api/admin/institution-inquiries/route')).GET(),
  'PATCH admin-institution-inquiries': async r => (await import('@/app/api/admin/institution-inquiries/route')).PATCH(r),
  'GET admin-institution-usage': async () => (await import('@/app/api/admin/institution-usage/route')).GET(),
  'GET admin-library-resources': async () => (await import('@/app/api/admin/library-resources/route')).GET(),
  'POST admin-library-resources': async r => (await import('@/app/api/admin/library-resources/route')).POST(r),
  'GET admin-music-playlists': async () => (await import('@/app/api/admin/music-playlists/route')).GET(),
  'POST admin-music-playlists': async r => (await import('@/app/api/admin/music-playlists/route')).POST(r),
  'PATCH admin-music-playlists': async r => (await import('@/app/api/admin/music-playlists/route')).PATCH(r),
  'GET admin-banners': async r => (await import('@/app/api/admin/ads/route')).GET(r),
  'GET admin-billing-plans': async () => (await import('@/app/api/admin/billing/plans/route')).GET(),
  'GET profile-username': async r => (await import('@/app/api/auth/check-username/route')).GET(r),
  'POST profile-avatar': async r => (await import('@/app/api/profile/avatar/route')).POST(r),
  'GET profile-completion': async () => (await import('@/app/api/profile/completion/route')).GET(),
  'POST profile-completion': async r => (await import('@/app/api/profile/completion/route')).POST(r),
  'POST profile-gender': async r => (await import('@/app/api/profile/gender/route')).POST(r),
  'GET admin-users': async r => (await import('@/app/api/admin/users/route')).GET(r),
  'GET admin-subjects': async () => (await import('@/app/api/admin/subjects/route')).GET(),
  'GET admin-chapters': async r => (await import('@/app/api/admin/chapters/route')).GET(r),
  'POST admin-chapters': async r => (await import('@/app/api/admin/chapters/route')).POST(r),
  'GET notification-settings': async () => (await import('@/app/api/preferences/notifications/route')).GET(),
  'POST notification-settings': async r => (await import('@/app/api/preferences/notifications/route')).POST(r),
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
// Account access remains available for a user who must complete setup.
const accountTools=new Set(['ensure','profile-completion','profile-gender','profile-username','profile-avatar','notification-settings',
  'delete-request','delete-confirm','linked-accounts','linked-target','linked-attempt','support-email']);
type Context={params:Promise<{tool:string}>};
async function dispatch(req:NextRequest, context:Context) {
  try {
    const {tool}=await context.params;
    const handler=handlers[req.method+' '+tool];
    if(!handler)return mobileJson({error:'Unsupported operation'},404);
    if(req.headers.has('cookie'))return mobileJson({error:'Mobile bearer session required'},400);
    const ctx=await authenticateMobile(req);
    if(!ctx || ctx.user.is_anonymous)return mobileJson({error:'Login required'},401);
    if(!accountTools.has(tool) && tool!=='image'){
      const setup=await getStudentCompletionState(ctx.client,ctx.user.id);
      if(setup.status!=='complete')return mobileJson({
        status:setup.status==='required'?'profile_completion_required':'profile_setup_unavailable',
        error:setup.status==='required'?'Complete your class and gender first.':'Could not load your Study profile. Try again.',
      },setup.status==='required'?403:503);
    }
    if((tool==='share'||tool==='papers'||tool==='paper')&&!smartSyllabusEnabled()&&!await legacyQuestionAccessAllowed())return mobileJson({error:'Smart Syllabus unavailable'},409);
    if(req.method!=='GET'){
      const type=req.headers.get('content-type')||'';
      const multipart=tool==='scan'||tool==='profile-avatar';
      if(!(multipart?type.startsWith('multipart/form-data'):type.startsWith('application/json')))
        return mobileJson({error:'Unsupported format'},415);
      const limit=multipart?8*1024*1024:512*1024;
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
