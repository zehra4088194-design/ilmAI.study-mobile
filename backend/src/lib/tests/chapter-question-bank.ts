import { currentTextbookChapterIds,type MappedTextbookRoot } from '@/lib/curriculum/current-textbook-roots';
import { bankNumericalRows, isStoredNumerical, withoutNumericalCopies, writtenKey } from './numerical-classification';
import { loadNumericalEvidence } from './numerical-evidence';
import { legacyQuestionAccessAllowed } from '@/lib/syllabus/legacy-access';
import { smartSyllabusEnabled, selectSyllabusQuestions, SyllabusShortageError, type SyllabusQuestion } from '@/lib/syllabus/policy';
import { syllabusDb,readAll,syllabusPool,syllabusChapterPool, selectableSyllabusBooks } from '@/lib/syllabus/server';
import { nanoid } from 'nanoid';
import { getCorrectOptionIndex } from '@/lib/diagnostic/questions';
import { createServiceClient } from '@/lib/supabase/service';
import {
  buildResourceSourceTest,
  filterSavedSourceMcqs,
  sanitizeSourceQuestionText,
} from '@/lib/resources/source-fallback';
import { fetchResourceContext, getResourceForProcessing } from '@/lib/resources/server';
import { pickDistinctQuestionGroups, uniqueByQuestion, type DifficultyFilter } from '@/lib/tests/paper-selection';

export type BankMcq = {
  q: string;
  opts: string[];
  correct: number;
  exp: string;
  difficulty?: string | null;
};

export type BankSubjectiveQuestion = {
  q: string;
  marks: number;
  keyPoints: string[];
  modelAnswer: string;
  guide?: string;
  difficulty?: string | null;
};

export type BankExtendedQuestion = {
  q: string;
  marks: number;
  subtype?: string;
  keyPoints: string[];
  modelAnswer: string;
  difficulty?: string | null;
};

export type ChapterQuestionPaper = {
  subject: { id: string; name: string };
  chapter: { id: string; name: string };
  gradeLevel: string;
  mcqs: BankMcq[];
  shortQuestions: BankSubjectiveQuestion[];
  longQuestions: BankSubjectiveQuestion[];
  letterQuestions: BankExtendedQuestion[];
  vocabQuestions: BankExtendedQuestion[];
  grammarQuestions: BankExtendedQuestion[];
  numericalQuestions: BankExtendedQuestion[];
  // Always empty here — populated only by the teacher/tests/generate route from hand-typed
  // input, since there's no chapter-bank category for "anything else" to pick from.
  extraQuestions: BankExtendedQuestion[];
  sourceCount: number;
  syllabusBookId?:string;
  syllabusChapterIds?:string[];
  legacyChapterIds?:string[];
  questionScope?: "full";
};

type GenerateOptions = {
  subjectId: string;
  chapterId: string;
  gradeLevel?: string;
  board?: string;
  syllabusNodeId?: string;
  syllabusBookId?:string;
  syllabusChapterIds?:string[];
  fullChapterIds?:string[];
  fullBookId?:string;
  mcqCount: number;
  shortCount: number;
  longCount: number;
  letterCount?: number;
  vocabCount?: number;
  grammarCount?: number;
  numericalCount?: number;
  difficulty?: DifficultyFilter;
};

export function normalizeMcq(value: any): BankMcq | null {
  const q = String(value?.q || value?.text || value?.question || '').trim();
  const rawOptions = value?.opts || value?.options;
  const opts = Array.isArray(rawOptions)
    ? rawOptions
        .map((option: any) => String(option?.text ?? option))
        .slice(0, 4)
    : [];
  const rawCorrect = value?.correct ?? value?.correctAnswer ?? value?.correct_answer;
  const correct = getCorrectOptionIndex(rawOptions, rawCorrect);
  if (correct === null) return null;
  const normalized = filterSavedSourceMcqs([
    { q, opts, correct, exp: String(value?.exp || value?.explanation || '') },
  ])[0];
  if (!normalized) return null;
  const difficulty = value?.difficulty ? String(value.difficulty).toUpperCase() : null;
  return { ...normalized, difficulty };
}

export function normalizeSubjective(value: any, defaultMarks: number): BankSubjectiveQuestion | null {
  const q = sanitizeSourceQuestionText(value?.q || value?.text || value?.question);
  if (!q) return null;
  const keyPoints = Array.isArray(value?.keyPoints)
    ? value.keyPoints.map(String).filter(Boolean)
    : Array.isArray(value?.correct_answer)
      ? value.correct_answer.map(String).filter(Boolean)
      : [];
  const modelAnswer = String(
    value?.modelAnswer || value?.model_answer || value?.answer ||
    (typeof value?.correct_answer === 'string' ? value.correct_answer : '') ||
    value?.explanation || keyPoints.join(' ')
  ).trim();
  return {
    q,
    marks: Number(value?.marks) || defaultMarks,
    keyPoints,
    modelAnswer,
    guide: value?.guide ? String(value.guide) : undefined,
    difficulty: value?.difficulty ? String(value.difficulty).toUpperCase() : null,
  };
}

function normalizeExtended(value: any, defaultMarks: number): BankExtendedQuestion | null {
  const q = sanitizeSourceQuestionText(value?.q || value?.text);
  if (!q) return null;
  const keyPoints = Array.isArray(value?.keyPoints)
    ? value.keyPoints.map(String).filter(Boolean)
    : [];
  const modelAnswer = String(value?.modelAnswer || value?.model_answer || (typeof value?.correct_answer === 'string' ? value.correct_answer : '') || keyPoints.join(' ')).trim();
  return {
    q,
    marks: Number(value?.marks) || defaultMarks,
    subtype: value?.subtype ? String(value.subtype) : undefined,
    keyPoints,
    modelAnswer,
    difficulty: value?.difficulty ? String(value.difficulty).toUpperCase() : null,
  };
}

async function sourcePaper(resourceId: string, title: string, counts: GenerateOptions) {
  const resource = await getResourceForProcessing('library', resourceId);
  if (!resource) return null;
  const context = await fetchResourceContext(resource);
  return buildResourceSourceTest(title, context, {
    mcq: Math.max(30, counts.mcqCount),
    short: Math.max(15, counts.shortCount),
    long: Math.max(8, counts.longCount),
  });
}

async function approvedChapterPaper(options:GenerateOptions):Promise<ChapterQuestionPaper>{
 const db=syllabusDb();
 const {data:subject,error:subjectError}=await db.from('subjects').select('id,name,grade_levels').eq('id',options.subjectId).single();
 if(subjectError||!subject)throw Error('Invalid subject');
 let bookId:string,grade:string,chapter:{id:string;name:string},rootIds:string[],legacyChapterIds:string[],pool:Awaited<ReturnType<typeof syllabusPool>>;
 if(options.syllabusBookId||options.syllabusChapterIds){
  if(!options.syllabusBookId||!options.syllabusChapterIds?.length||options.syllabusNodeId)throw Error('Select a subject and one or more syllabus chapters');
  const {data:book,error}=await db.from('smart_syllabus_books').select('id,subject_id,grade_level,board').eq('id',options.syllabusBookId).maybeSingle();
  if(error||!book||book.subject_id!==subject.id||book.grade_level!==options.gradeLevel||(options.board&&book.board!==options.board))throw Error('Invalid book for the selected class and subject');
  bookId=book.id;grade=book.grade_level;rootIds=[...new Set(options.syllabusChapterIds)];
  pool=await syllabusChapterPool(bookId,rootIds);
  const roots=await readAll<{id:string;title:string;chapter_id:string|null;sort_order:number}>(()=>db.from('smart_syllabus_tree').select('id,title,chapter_id,sort_order').eq('book_id',bookId).is('parent_id',null).is('retired_at',null).eq('effective_enabled',true).in('id',rootIds).order('sort_order').order('id'));
  if(roots.length!==rootIds.length)throw Error('Selected syllabus chapters changed; refresh and try again');
  chapter={id:roots[0].id,name:roots.map(r=>r.title).join(' · ')};
  rootIds=roots.map(r=>r.id);
  legacyChapterIds=[...new Set(roots.flatMap(r=>r.chapter_id?[r.chapter_id]:[]))];
 }else{
  const {data:legacy,error}=await db.from('chapters').select('id,name,subject_id').eq('id',options.chapterId).single();
  if(error||!legacy||legacy.subject_id!==subject.id)throw Error('Invalid chapter');
  const roots=await readAll<{id:string;book_id:string}>(()=>db.from('smart_syllabus_tree').select('id,book_id').eq('chapter_id',options.chapterId).is('parent_id',null).eq('effective_enabled',true).is('retired_at',null).order('id'));
  const books=await readAll<{id:string;grade_level:string;board:string}>(()=>db.from('smart_syllabus_books').select('id,grade_level,board').eq('subject_id',options.subjectId).order('id'));
  const allowed=new Set(books.filter(b=>(!options.gradeLevel||b.grade_level===options.gradeLevel)&&(!options.board||b.board===options.board)).map(b=>b.id));
  const matching=roots.filter(r=>allowed.has(r.book_id));if(matching.length!==1)throw Error('Choose an unambiguous approved syllabus chapter in Test Studio');
  const root=matching[0];bookId=root.book_id;grade=books.find(b=>b.id===bookId)?.grade_level??'';chapter={id:legacy.id,name:legacy.name};rootIds=[root.id];legacyChapterIds=[legacy.id];
  let nodeId=root.id;if(options.syllabusNodeId){const {data:n,error:e}=await db.from('smart_syllabus_tree').select('id').eq('id',options.syllabusNodeId).eq('book_id',bookId).contains('ancestor_ids',[root.id]).eq('effective_enabled',true).maybeSingle();if(e||!n)throw Error('Invalid sub-topic');nodeId=n.id;}
  pool=await syllabusPool(bookId,nodeId);
 }
 const counts={mcq:options.mcqCount,short:options.shortCount,long:options.longCount,numerical:options.numericalCount??0};
 const {selected,shortages}=selectSyllabusQuestions(pool,counts,Math.random,options.difficulty);
 if(Object.keys(shortages).length)throw new SyllabusShortageError(shortages);
 if(!selected.length)throw Error('Select at least one available question');
 const written=(q:any)=>({q:q.question_text,marks:q.marks,keyPoints:[],modelAnswer:q.model_answer,guide:q.explanation,difficulty:q.difficulty,syllabusQuestionId:q.id});
 return {subject:{id:subject.id,name:subject.name},chapter,gradeLevel:grade,syllabusBookId:bookId,syllabusChapterIds:rootIds,legacyChapterIds,mcqs:selected.filter(q=>q.question_type==='mcq').map(q=>({q:q.question_text,opts:q.options,correct:q.correct_index!,exp:q.explanation,difficulty:q.difficulty,syllabusQuestionId:q.id})),shortQuestions:selected.filter(q=>q.question_type==='short').map(written),longQuestions:selected.filter(q=>q.question_type==='long').map(written),letterQuestions:[],vocabQuestions:[],grammarQuestions:[],numericalQuestions:selected.filter(q=>q.question_type==='numerical').map(written),extraQuestions:[],sourceCount:rootIds.length};
}

type FullCounts = {mcq:number;short:number;long:number;numerical:number};
type FullRoot = {id:string;title:string;parent_id:null;effective_enabled:boolean;number:null;sort_order:number};
type FullPools={mcqs:BankMcq[];shortQuestions:BankSubjectiveQuestion[];longQuestions:BankSubjectiveQuestion[];numericalQuestions:BankExtendedQuestion[]};
const blankPools=():FullPools=>({mcqs:[],shortQuestions:[],longQuestions:[],numericalQuestions:[]});
/** Full textbook scope is distinct from ALP. Use only verified canonical questions
 * for current edition chapters, even if those chapters are excluded from ALP. */
async function fullChapterBank(subjectId:string,gradeLevel:string,fullBookId?:string,chapterIds?:string[]){
 if(!await legacyQuestionAccessAllowed())throw Error('Full syllabus question bank is disabled');
 const db=syllabusDb();
 const {data:subject,error}=await db.from('subjects').select('id,name,grade_levels').eq('id',subjectId).eq('is_active',true).maybeSingle();
 if(error||!subject||!subject.grade_levels?.includes(gradeLevel))throw Error('Invalid class or subject');
 const candidates=(await selectableSyllabusBooks()).filter(b=>b.subject_id===subjectId&&b.grade_level===gradeLevel);
 const chosen=fullBookId?candidates.find(b=>b.id===fullBookId):candidates.length===1?candidates[0]:undefined;
 if((fullBookId&&!chosen)||(candidates.length>1&&!chosen)||(/^GRADE_(9|10|11|12)$/.test(gradeLevel)&&!chosen))throw Error('Choose the current textbook edition');
 const chapters=await readAll<{id:string;name:string;order_index:number;grade_levels:string[]}>(()=>db.from('chapters').select('id,name,order_index,grade_levels').eq('subject_id',subjectId).eq('is_active',true).contains('grade_levels',[gradeLevel]).order('order_index').order('id'));
 const mapped=chosen?await readAll<MappedTextbookRoot>(()=>db.from('smart_syllabus_tree').select('chapter_id,source_metadata').eq('book_id',chosen.id).is('parent_id',null).is('retired_at',null).order('sort_order').order('id')):null;
 const mappedIds=mapped?currentTextbookChapterIds(mapped):null;
 const nodes:FullRoot[]=chapters.filter(c=>!mappedIds||mappedIds.has(c.id)).map(c=>({id:c.id,title:c.name,parent_id:null,effective_enabled:true,number:null,sort_order:c.order_index}));
 const ids=chapterIds?[...new Set(chapterIds)]:nodes.map(n=>n.id);
 if(chapterIds&&(!ids.length||ids.length>100||ids.some(id=>!nodes.some(n=>n.id===id))))throw Error('Invalid chapter for this textbook edition');
 const rows=ids.length?await readAll<any>(()=>db.from('questions').select('id,chapter_id,type,question_type,text,options,correct_answer,explanation,marks,difficulty,metadata').eq('subject_id',subjectId).eq('is_verified',true).is('metadata->>duplicate_of',null).in('chapter_id',ids).order('id')):[];
 const pools=new Map<string,FullPools>(ids.map(id=>[id,blankPools()]));
 const sourceQuestions:SyllabusQuestion[]=[];
 const evidence=await loadNumericalEvidence(db,rows);
 for(const row of rows){
  const pool=pools.get(row.chapter_id);if(!pool)continue;
  if(row.type==='MCQ'){const q=normalizeMcq(row);if(q){pool.mcqs.push(q);
   // Legacy IDs deliberately remain separate from smart-syllabus IDs.
   if(Number.isInteger(row.marks)&&row.marks>0&&row.marks<=100)sourceQuestions.push({id:row.id,node_id:row.chapter_id,question_type:'mcq',question_text:q.q,options:q.opts,correct_index:q.correct,model_answer:'',explanation:q.exp,marks:row.marks,difficulty:q.difficulty||'MEDIUM'});
  }}
  else if(row.type==='SHORT'||row.type==='LONG'||row.type==='NUMERICAL'){
   const numerical=isStoredNumerical(row,evidence);
   const q=normalizeSubjective(row,numerical?5:row.type==='SHORT'?3:8);if(!q?.modelAnswer)continue;
   if(numerical)pool.numericalQuestions.push({...q,subtype:'numerical'});else if(row.type==='SHORT')pool.shortQuestions.push(q);else pool.longQuestions.push(q);
   if(Number.isInteger(q.marks)&&q.marks>0&&q.marks<=100)sourceQuestions.push({id:row.id,node_id:row.chapter_id,question_type:numerical?'numerical':row.type==='SHORT'?'short':'long',question_text:q.q,options:[],correct_index:null,model_answer:q.modelAnswer,explanation:q.guide||String(row.explanation||''),marks:q.marks,difficulty:q.difficulty||'MEDIUM'});
  }
 }
 for(const p of pools.values()){p.longQuestions=withoutNumericalCopies(p.longQuestions,p.numericalQuestions);p.shortQuestions=withoutNumericalCopies(p.shortQuestions,p.numericalQuestions);}
 const numericalKeys=new Set(sourceQuestions.filter(q=>q.question_type==='numerical').map(q=>q.node_id+':'+writtenKey(q)));
 return {subject,nodes,pools,ids,sourceQuestions:sourceQuestions.filter(q=>(q.question_type!=='long'&&q.question_type!=='short')||!numericalKeys.has(q.node_id+':'+writtenKey(q)))};
}
/** The student attempt route uses the same verified current-edition pool,
 * with canonical IDs retained for exact snapshot revalidation. */
export async function fullSyllabusQuestionPool(subjectId:string,gradeLevel:string,bookId:string,chapterIds?:string[]){
 const {nodes,sourceQuestions}=await fullChapterBank(subjectId,gradeLevel,bookId,chapterIds);
 return {nodes,questions:sourceQuestions};
}
export async function fullChapterCatalog(subjectId:string,gradeLevel:string,fullBookId?:string){
 const {nodes,pools}=await fullChapterBank(subjectId,gradeLevel,fullBookId);
 const availability:Record<string,FullCounts>={};
 for(const [id,p] of pools)availability[id]={mcq:uniqueByQuestion(p.mcqs).length,short:uniqueByQuestion(p.shortQuestions).length,long:uniqueByQuestion(p.longQuestions).length,numerical:uniqueByQuestion(p.numericalQuestions).length};
 return {nodes,availability};
}
async function fullChapterPaper(options:GenerateOptions):Promise<ChapterQuestionPaper>{
 if(!options.gradeLevel||!options.fullChapterIds)throw Error('Select a class and chapters');
 const {subject,nodes,pools,ids}=await fullChapterBank(options.subjectId,options.gradeLevel,options.fullBookId,options.fullChapterIds);
 const union=blankPools();
 for(const pool of pools.values()){union.mcqs.push(...pool.mcqs);union.shortQuestions.push(...pool.shortQuestions);union.longQuestions.push(...pool.longQuestions);union.numericalQuestions.push(...pool.numericalQuestions);}
 const chosen=pickDistinctQuestionGroups(union,{mcqs:options.mcqCount,shortQuestions:options.shortCount,longQuestions:options.longCount,numericalQuestions:options.numericalCount??0},options.difficulty);
 return {subject:{id:subject.id,name:subject.name},chapter:{id:ids[0]!,name:nodes.filter(n=>ids.includes(n.id)).map(n=>n.title).join(' · ')},gradeLevel:options.gradeLevel,legacyChapterIds:ids,questionScope:'full',...chosen,letterQuestions:[],vocabQuestions:[],grammarQuestions:[],extraQuestions:[],sourceCount:ids.length};
}

export async function generateChapterQuestionPaper(options: GenerateOptions): Promise<ChapterQuestionPaper> {
  if(options.fullChapterIds){if(options.syllabusBookId||options.syllabusChapterIds||options.syllabusNodeId)throw Error("Conflicting syllabus scopes");return fullChapterPaper(options);}
  if (smartSyllabusEnabled() && (options.syllabusBookId || options.syllabusChapterIds || options.syllabusNodeId || !(await legacyQuestionAccessAllowed()))) return approvedChapterPaper(options);
  const db = createServiceClient() as any;
  // questions + resource_mcq_sets now live in the standalone question-bank project.
  const questionBank = createServiceClient() as any;
  // library_resources now lives in the standalone pdf-storage project.
  const pdfStorage = createServiceClient() as any;
  let resourcesQuery = pdfStorage
    .from('library_resources')
    .select('id, title')
    .eq('subject_id', options.subjectId)
    .eq('chapter_id', options.chapterId);
  if (options.gradeLevel) {
    resourcesQuery = resourcesQuery.or(`grade_level.eq.${options.gradeLevel},grade_level.is.null`);
  }
  if (options.board) {
    resourcesQuery = resourcesQuery.or(`board.eq.${options.board},board.is.null`);
  }
  resourcesQuery = resourcesQuery.order('created_at', { ascending: false }).limit(30);
  const [{ data: subject }, { data: chapter }, { data: resources }, { data: databaseQuestions }] = await Promise.all([
    db.from('subjects').select('id, name, grade_levels').eq('id', options.subjectId).maybeSingle(),
    db.from('chapters').select('id, name, subject_id').eq('id', options.chapterId).maybeSingle(),
    resourcesQuery,
    readAll<any>(()=>questionBank
      .from('questions')
      .select('id, type, question_type, text, options, correct_answer, explanation, marks, tags, difficulty, metadata').is('metadata->>duplicate_of', null)
      .eq('subject_id', options.subjectId)
      .eq('chapter_id', options.chapterId)
      .eq('is_verified',true)
      .order('id')).then(data=>({data})),
  ]);

  if (!subject || !chapter || chapter.subject_id !== subject.id)
    throw new Error('The selected subject or chapter was not found.');
  if (
    options.gradeLevel &&
    Array.isArray(subject.grade_levels) &&
    subject.grade_levels.length &&
    !subject.grade_levels.includes(options.gradeLevel)
  ) {
    throw new Error('The selected subject is not available for this class.');
  }
  const resourceRows = resources || [];
  const resourceIds = resourceRows.map((resource: any) => resource.id);
  const { data: cachedBanks } = resourceIds.length
    ? await questionBank
        .from('resource_mcq_sets')
        .select('resource_id, questions, short_questions, long_questions, extended_questions, status')
        .eq('resource_kind', 'library')
        .in('resource_id', resourceIds)
        .eq('status', 'ready')
    : { data: [] };

  const mcqs: BankMcq[] = [];
  const shortQuestions: BankSubjectiveQuestion[] = [];
  const longQuestions: BankSubjectiveQuestion[] = [];
  const letterQuestions: BankExtendedQuestion[] = [];
  const vocabQuestions: BankExtendedQuestion[] = [];
  const grammarQuestions: BankExtendedQuestion[] = [];
  const numericalQuestions: BankExtendedQuestion[] = [];

  // Classify even when zero numericals are requested; they may not leak back
  // into the ordinary long-question pool on a long-only paper.
  const cachedWritten=(cachedBanks||[]).flatMap((bank:any)=>[...(bank.short_questions||[]),...(bank.long_questions||[]),...bankNumericalRows(bank)]);
  const evidence=await loadNumericalEvidence(questionBank,databaseQuestions||[],cachedWritten);
  for (const row of databaseQuestions || []) {
    const type = String(row.type || '').toUpperCase();
    if (type === 'MCQ') {
      const item = normalizeMcq(row);
      if (item) mcqs.push(item);
    } else if (type === 'SHORT') {
      const numerical=isStoredNumerical(row,evidence);
      const item=normalizeSubjective(row,numerical?5:3);
      if(item){if(numerical&&item.modelAnswer)numericalQuestions.push({...item,subtype:'numerical'});else if(!numerical)shortQuestions.push(item);}
    } else if (type === 'LONG') {
      const numerical=isStoredNumerical(row,evidence);
      const item = normalizeSubjective(row,numerical?5:8);
      if(item?.modelAnswer){if(numerical)numericalQuestions.push({...item,subtype:'numerical'});else longQuestions.push(item);}
    } else if (type === 'LETTER') {
      const item = normalizeExtended(row, 3);
      if (item) letterQuestions.push(item);
    } else if (type === 'VOCAB') {
      const item = normalizeExtended(row, 3);
      if (item) vocabQuestions.push(item);
    } else if (type === 'GRAMMAR') {
      const item = normalizeExtended(row, 3);
      if (item) grammarQuestions.push(item);
    } else if (type === 'NUMERICAL') {
      const item = normalizeSubjective(row,5);
      if(item?.modelAnswer)numericalQuestions.push({...item,subtype:'numerical'});
    }
  }

  const cachedResourceIds = new Set<string>();
  for (const bank of cachedBanks || []) {
    cachedResourceIds.add(bank.resource_id);
    for (const raw of bank.questions || []) {
      const item = normalizeMcq(raw);
      if (item) mcqs.push(item);
    }
    for (const raw of bank.short_questions || []) {
      const numerical=isStoredNumerical(raw,evidence);
      const item=normalizeSubjective(raw,numerical?5:3);
      if(item){if(numerical&&item.modelAnswer)numericalQuestions.push({...item,subtype:'numerical'});else if(!numerical)shortQuestions.push(item);}
    }
    for (const raw of bank.long_questions || []) {
      const numerical=isStoredNumerical(raw,evidence);
      const item=normalizeSubjective(raw,numerical?5:8);
      if(item?.modelAnswer){if(numerical)numericalQuestions.push({...item,subtype:'numerical'});else longQuestions.push(item);}
    }
    const extendedQs = bank.extended_questions || {};
    for (const raw of extendedQs['LETTER'] || []) {
      const item = normalizeExtended(raw, 3);
      if (item) letterQuestions.push(item);
    }
    for (const raw of extendedQs['VOCAB'] || []) {
      const item = normalizeExtended(raw, 3);
      if (item) vocabQuestions.push(item);
    }
    for (const raw of extendedQs['GRAMMAR'] || []) {
      const item = normalizeExtended(raw, 3);
      if (item) grammarQuestions.push(item);
    }
    for (const raw of bankNumericalRows(bank)) {
      const item=normalizeSubjective(raw,5);
      if(item?.modelAnswer)numericalQuestions.push({...item,subtype:'numerical'});
    }
  }

  const needsSourceFallback =
    mcqs.length < options.mcqCount ||
    shortQuestions.length < options.shortCount ||
    longQuestions.length < options.longCount;
  if (needsSourceFallback && !smartSyllabusEnabled()) {
    const candidates = resourceRows
      .filter((resource: any) => !cachedResourceIds.has(resource.id))
      .concat(resourceRows.filter((resource: any) => cachedResourceIds.has(resource.id)))
      .slice(0, 8);
    for (const resource of candidates) {
      try {
        const paper = await sourcePaper(resource.id, resource.title, options);
        if (!paper) continue;
        mcqs.push(...(paper.mcqs.map((item) => normalizeMcq(item)).filter(Boolean) as BankMcq[]));
        shortQuestions.push(
          ...(paper.shortQs.map((item) => normalizeSubjective(item, 3)).filter(Boolean) as BankSubjectiveQuestion[])
        );
        longQuestions.push(
          ...(paper.longQs.map((item) => normalizeSubjective(item, 8)).filter(Boolean) as BankSubjectiveQuestion[])
        );
      } catch (error) {
        console.warn(`Chapter bank skipped resource ${resource.id}:`, error);
      }
      if (
        mcqs.length >= options.mcqCount * 2 &&
        shortQuestions.length >= options.shortCount * 2 &&
        longQuestions.length >= options.longCount * 2
      )
        break;
    }
  }

  return {
    subject: { id: subject.id, name: subject.name },
    chapter: { id: chapter.id, name: chapter.name },
    gradeLevel: options.gradeLevel || subject.grade_levels?.[0] || '',
    ...pickDistinctQuestionGroups({
      mcqs, shortQuestions:withoutNumericalCopies(shortQuestions,numericalQuestions), longQuestions:withoutNumericalCopies(longQuestions,numericalQuestions), letterQuestions, vocabQuestions, grammarQuestions, numericalQuestions,
    }, {
      mcqs: options.mcqCount, shortQuestions: options.shortCount, longQuestions: options.longCount,
      letterQuestions: options.letterCount || 0, vocabQuestions: options.vocabCount || 0,
      grammarQuestions: options.grammarCount || 0, numericalQuestions: options.numericalCount || 0,
    }, options.difficulty),
    extraQuestions: [],
    sourceCount: resourceRows.length,
  };
}

export function chapterMcqsToQuizSession(
  paper: ChapterQuestionPaper,
  userId: string,
  sourceTitle = 'Chapter question bank'
) {
  const questions = paper.mcqs.map((question) => {
    const options = question.opts.map((text, optionIndex) => ({
      id: String.fromCharCode(97 + optionIndex),
      text,
    }));
    return {
      id: nanoid(),
      chapterId: paper.chapter.id,
      subjectId: paper.subject.id,
      type: 'MCQ' as const,
      difficulty: 'MEDIUM' as const,
      text: question.q,
      options,
      correctAnswer: options[question.correct]?.id || options[0]?.id || 'a',
      explanation: question.exp || 'Answer verified from the saved chapter source.',
      marks: 1,
      isVerified: true,
      timesAttempted: 0,
      correctRate: 0,
      createdAt: new Date().toISOString(),
    };
  });
  return {
    id: nanoid(),
    userId,
    subjectId: paper.subject.id,
    chapterIds: [paper.chapter.id],
    sourceTitle,
    questions,
    currentIndex: 0,
    answers: {},
    startedAt: new Date().toISOString(),
    timeSpent: 0,
    status: 'IN_PROGRESS',
    totalMarks: questions.length,
    correctCount: 0,
    incorrectCount: 0,
    skippedCount: 0,
    mode: 'PRACTICE',
  };
}
