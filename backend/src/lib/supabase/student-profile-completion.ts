import type { SupabaseClient } from '@supabase/supabase-js';
import type { Database } from './database.types';
import {
  needsProfileCompletion, studentProfileRequirements, validEarlyLearningClass, validStudyGrade,
  validStudyText, hasStudyText, validStudentGender, maySelectNotEnrolled,
} from '@/lib/utils/checkProfileComplete';

type Client = SupabaseClient<Database>;
const PROFILE_FIELDS = 'role,grade_level,early_learning_class,education_level,university_program,university_semester,gender,gender_changed_at,date_of_birth';
type Profile = Pick<Database['public']['Tables']['profiles']['Row'],
  'role' | 'grade_level' | 'early_learning_class' | 'education_level' | 'university_program' | 'university_semester' | 'gender' | 'gender_changed_at' | 'date_of_birth'>;

export type StudentCompletionState =
  | { status: 'unavailable' }
  | { status: 'missing' }
  | { status: 'complete'; profile: Profile; exempt: boolean }
  | { status: 'required'; profile: Profile; needsClass: boolean; needsGender: boolean };

export async function getStudentCompletionState(supabase: Client, userId: string): Promise<StudentCompletionState> {
  const { data: profile, error } = await supabase.from('profiles').select(PROFILE_FIELDS).eq('id', userId).maybeSingle();
  if (error) return { status: 'unavailable' };
  if (!profile) return { status: 'missing' };
  if (!needsProfileCompletion(profile)) return { status: 'complete', profile, exempt: profile.role !== 'student' };

  // The active role in an institution is authoritative. A legacy global student
  // who became a teacher/staff member must never be forced through student setup.
  const [schools, colleges] = await Promise.all([
    supabase.from('school_memberships').select('member_role').eq('profile_id', userId).eq('status', 'active'),
    supabase.from('college_memberships').select('member_role').eq('profile_id', userId).eq('status', 'active'),
  ]);
  if ([...(schools.data ?? []), ...(colleges.data ?? [])].some((row) => row.member_role !== 'student')) {
    return { status: 'complete', profile, exempt: true };
  }
  if (schools.error || colleges.error) return { status: 'unavailable' };
  return { status: 'required', profile, ...studentProfileRequirements(profile) };
}

export function completionView(state: StudentCompletionState) {
  if (state.status !== 'required') return { status: state.status };
  const profile = state.profile;
  return {
    status: state.status, needsClass: state.needsClass, needsGender: state.needsGender,
    educationLevel: profile.education_level === 'university' ? 'university' : 'school',
    program: hasStudyText(profile.university_program) ? profile.university_program.trim() : '',
    semester: hasStudyText(profile.university_semester) ? profile.university_semester.trim() : '',
    canSelectNotEnrolled: maySelectNotEnrolled(profile.date_of_birth),
  };
}
export type CompletionView = ReturnType<typeof completionView>;

export type StudentCompletionInput = {
  gender?: unknown;
  study?: { mode?: unknown; grade?: unknown; earlyClass?: unknown; program?: unknown; semester?: unknown };
};
export type CompletionResult = { success: true } | { success: false; error: string; status: number };

export async function saveMissingStudentProfile(supabase: Client, userId: string, raw: unknown): Promise<CompletionResult> {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return { success: false, error: 'Invalid profile details.', status: 400 };
  const input = raw as StudentCompletionInput;
  const state = await getStudentCompletionState(supabase, userId);
  if (state.status === 'unavailable' || state.status === 'missing') return { success: false, error: 'Could not load your profile. Please try again.', status: 503 };
  if (state.status === 'complete') return { success: true }; // no changes to an existing complete or non-student account
  const { profile, needsClass, needsGender } = state;
  const patch: Database['public']['Tables']['profiles']['Update'] = {};
  if (needsGender) {
    if (!validStudentGender(input.gender)) return { success: false, error: 'Select your gender.', status: 400 };
    patch.gender = input.gender;
    patch.gender_changed_at = new Date().toISOString();
  }
  if (needsClass) {
    const study = input.study;
    if (!study || typeof study !== 'object' || Array.isArray(study)) return { success: false, error: 'Select your class or university program.', status: 400 };
    if (profile.education_level === 'university' || study.mode === 'university') {
      if (study.mode !== 'university') return { success: false, error: 'Complete your existing university program and semester.', status: 400 };
      const program = hasStudyText(profile.university_program) ? profile.university_program : study.program;
      const semester = hasStudyText(profile.university_semester) ? profile.university_semester : study.semester;
      if ((!hasStudyText(profile.university_program) && !validStudyText(program)) || (!hasStudyText(profile.university_semester) && !validStudyText(semester))) return { success: false, error: 'Program and semester are required.', status: 400 };
      if (!hasStudyText(profile.university_program)) patch.university_program = String(program).trim();
      if (!hasStudyText(profile.university_semester)) patch.university_semester = String(semester).trim();
      patch.education_level = 'university';
    } else if (study.mode === 'grade' && validStudyGrade(study.grade)) {
      patch.grade_level = study.grade;
      patch.education_level = ['GRADE_11', 'GRADE_12', 'A_LEVEL'].includes(study.grade) ? 'college' : 'school';
    } else if (study.mode === 'early' && validEarlyLearningClass(study.earlyClass, profile.date_of_birth)) {
      patch.early_learning_class = study.earlyClass;
      patch.education_level = 'school';
    } else return { success: false, error: 'Select a valid class.', status: 400 };
  }
  // Flags are a convenience only, not the source of truth. Re-validate actual
  // values and avoid overwriting concurrently filled details from another device.
  const updated = { ...profile, ...patch };
  if (needsProfileCompletion(updated)) return { success: false, error: 'Class and gender are required.', status: 400 };
  patch.onboarding_completed = true;
  patch.is_profile_complete = true;
  let query = supabase.from('profiles').update(patch).eq('id', userId).eq('role', 'student');
  const watched = ['gender', 'grade_level', 'early_learning_class', 'education_level', 'university_program', 'university_semester', 'date_of_birth'] as const;
  for (const key of watched) query = profile[key] == null ? query.is(key, null) : query.eq(key, profile[key]!);
  const { data, error } = await query.select('id').maybeSingle();
  if (error) return { success: false, error: 'Could not save your profile. Please try again.', status: 503 };
  if (!data) return { success: false, error: 'Your profile changed. Refresh and try again.', status: 409 };
  return { success: true };
}
