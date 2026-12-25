import { GRADE_LEVELS } from '@/lib/constants';
import { calculateAge, KIDS_DASHBOARD_AGE_CUTOFF } from '@/lib/kids/eligibility';
import type { Database } from '@/lib/supabase/database.types';

export type GradeLevel = Database['public']['Enums']['grade_level'];
export type StudentGender = 'girl' | 'boy';
export const EARLY_LEARNING_CLASSES = [
  { value: 'NOT_ENROLLED', label: 'Not in school yet' },
  { value: 'PRESCHOOL', label: 'Preschool / Playgroup' },
  { value: 'NURSERY', label: 'Nursery' },
  { value: 'KG', label: 'Kindergarten / KG / Prep' },
  ...Array.from({ length: 8 }, (_, i) => ({ value: 'GRADE_' + (i + 1), label: 'Grade ' + (i + 1) })),
] as const;

export type CompletionProfile = {
  role: string;
  gender?: string | null;
  grade_level?: string | null;
  early_learning_class?: string | null;
  education_level?: string | null;
  university_program?: string | null;
  university_semester?: string | null;
  date_of_birth?: string | null;
};

export const validStudentGender = (value: unknown): value is StudentGender => value === 'girl' || value === 'boy';
export const validStudyGrade = (value: unknown): value is GradeLevel => GRADE_LEVELS.some((grade) => grade.value === value);
export const hasStudyText = (value: unknown): value is string => typeof value === 'string' && value.trim().length > 0;
export const validStudyText = (value: unknown): value is string => hasStudyText(value) && value.trim().length <= 120;

export function maySelectNotEnrolled(dateOfBirth: string | null | undefined): boolean {
  const age = calculateAge(dateOfBirth);
  return age != null && age >= 0 && age < KIDS_DASHBOARD_AGE_CUTOFF;
}

export function validEarlyLearningClass(value: unknown, dateOfBirth?: string | null): value is string {
  return EARLY_LEARNING_CLASSES.some((item) => item.value === value)
    && (value !== 'NOT_ENROLLED' || maySelectNotEnrolled(dateOfBirth));
}

export function studentProfileRequirements(profile: CompletionProfile | null) {
  if (!profile || profile.role !== 'student') return { needsClass: false, needsGender: false };
  const needsClass = profile.education_level === 'university'
    ? !hasStudyText(profile.university_program) || !hasStudyText(profile.university_semester)
    : !validStudyGrade(profile.grade_level) && !validEarlyLearningClass(profile.early_learning_class, profile.date_of_birth);
  return { needsClass, needsGender: !validStudentGender(profile.gender) };
}

export function needsProfileCompletion(profile: CompletionProfile | null): boolean {
  const { needsClass, needsGender } = studentProfileRequirements(profile);
  return needsClass || needsGender;
}

export function safeProfileCompletionNext(value?: string | null): string {
  if (!value || !value.startsWith('/') || value.startsWith('//') || /%5c|%00/i.test(value) || value.includes('\\') || Array.from(value).some((char) => char.charCodeAt(0) < 32)) return '/dashboard';
  try {
    const url = new URL(value, 'https://study.example');
    if (url.origin !== 'https://study.example' || /^\/(onboarding|login|register|api)(\/|$)/.test(url.pathname)) return '/dashboard';
    return url.pathname + url.search + url.hash;
  } catch { return '/dashboard'; }
}

export function studentCompletionPath(next?: string | null) {
  const destination = safeProfileCompletionNext(next);
  return destination === '/dashboard' ? '/onboarding/class' : '/onboarding/class?next=' + encodeURIComponent(destination);
}
