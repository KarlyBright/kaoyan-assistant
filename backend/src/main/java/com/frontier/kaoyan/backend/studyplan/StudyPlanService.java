package com.frontier.kaoyan.backend.studyplan;

import com.frontier.kaoyan.backend.common.api.ApiException;
import com.frontier.kaoyan.backend.common.support.ClockProvider;
import com.frontier.kaoyan.backend.common.support.IdGenerator;
import com.frontier.kaoyan.backend.identity.AuthService;
import com.frontier.kaoyan.backend.studyplan.api.MilestoneResponse;
import com.frontier.kaoyan.backend.studyplan.api.PhaseResponse;
import com.frontier.kaoyan.backend.studyplan.api.ImportPlanSuggestionRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyMilestoneRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanPhaseRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanMetaResponse;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileRequest;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanProfileResponse;
import com.frontier.kaoyan.backend.studyplan.api.StudyPlanResponse;
import com.frontier.kaoyan.backend.studyplan.api.StudyTaskRequest;
import com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanDayResponse;
import com.frontier.kaoyan.backend.studyplan.api.StudyWeeklyPlanRequest;
import com.frontier.kaoyan.backend.studyplan.api.TaskResponse;
import com.frontier.kaoyan.backend.studyplan.api.WeeklyPlanResponse;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudyPlanService {

    private static final Pattern DAILY_HOURS_PATTERN = Pattern.compile("(\\d+)\\s*(?:小时|h|hours?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DAILY_HOURS_ZH_PATTERN = Pattern.compile("([零一二两三四五六七八九十]+)\s*个?\s*(?:小时|钟头)");
    private static final Pattern EXAM_DATE_PATTERN = Pattern.compile("(20\\d{2}-\\d{2}-\\d{2})");
    private static final Pattern ENGLISH_WORDS_PATTERN = Pattern.compile("(?:英语)?(?:每天|每日)?\\s*(\\d+)\\s*个?单词");
    private static final Pattern ENGLISH_READING_PATTERN = Pattern.compile("(?:英语)?(?:每天|每日)?\\s*(\\d+)\\s*篇(?:阅读|文章)");
    private static final Pattern REVIEW_CLAUSE_SPLIT_PATTERN = Pattern.compile("[，。,；;！？!\\n]+");
    private static final Pattern ACTION_PATTERN = Pattern.compile("(背|刷|做|完成|复习|看|学|整理|总结|听|记)");
    private static final List<String> WEEKDAY_LABEL_ORDER = List.of("周一", "周二", "周三", "周四", "周五", "周六", "周日");
    private static final int DEFAULT_DAILY_HOURS = 4;
    private static final List<String> DEFAULT_EXAM_SUBJECTS = List.of("英语", "政治", "专业课");
    private static final Logger log = LoggerFactory.getLogger(StudyPlanService.class);
    private final StudyTaskRepository studyTaskRepository;
    private final StudyWeeklyPlanRepository studyWeeklyPlanRepository;
    private final StudyPlanRepository studyPlanRepository;
    private final StudyPlanPhaseRepository studyPlanPhaseRepository;
    private final StudyPlanProfileRepository studyPlanProfileRepository;
    private final StudyPlanMapper studyPlanMapper;
    private final AuthService authService;
    private final IdGenerator idGenerator;
    private final ClockProvider clockProvider;
    private final ConcurrentMap<String, PlanProposal> planDraftStore = new ConcurrentHashMap<>();

    public StudyPlanService(
        StudyTaskRepository studyTaskRepository,
        StudyWeeklyPlanRepository studyWeeklyPlanRepository,
        StudyPlanRepository studyPlanRepository,
        StudyPlanPhaseRepository studyPlanPhaseRepository,
        StudyPlanProfileRepository studyPlanProfileRepository,
        StudyPlanMapper studyPlanMapper,
        AuthService authService,
        IdGenerator idGenerator,
        ClockProvider clockProvider
    ) {
        this.studyTaskRepository = studyTaskRepository;
        this.studyWeeklyPlanRepository = studyWeeklyPlanRepository;
        this.studyPlanRepository = studyPlanRepository;
        this.studyPlanPhaseRepository = studyPlanPhaseRepository;
        this.studyPlanProfileRepository = studyPlanProfileRepository;
        this.studyPlanMapper = studyPlanMapper;
        this.authService = authService;
        this.idGenerator = idGenerator;
        this.clockProvider = clockProvider;
    }

    @Transactional(readOnly = true)
    public StudyPlanResponse getStudyPlan(String userId) {
        return studyPlanRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, StudyPlanStatus.ACTIVE)
            .map(this::buildStudyPlanResponse)
            .orElseGet(this::emptyResponse);
    }

    @Transactional
    public StudyPlanResponse updateStudyPlanProfile(String userId, StudyPlanProfileRequest request) {
        StudyPlanEntity plan = ensureActivePlan(userId);
        LocalDate examDate = resolveExamDate(request.examDate());
        List<String> subjects = normalizeSubjects(request.examSubjects());
        plan.setTargetSchool(request.targetSchool().trim());
        plan.setTargetMajor(request.targetMajor().trim());
        plan.setExamSubjectsText(String.join("|", subjects));
        plan.setDailyHours(request.dailyHours());
        plan.setCurrentProgress(request.currentProgress().trim());
        plan.setExamDate(examDate.toString());
        plan.setUpdatedAt(clockProvider.now());
        studyPlanRepository.save(plan);
        authService.syncPlanProfile(userId, plan.getTargetSchool(), plan.getTargetMajor(), subjects);
        refreshPlanProgress(plan.getId());
        return buildStudyPlanResponse(plan);
    }

    @Transactional
    public StudyPlanResponse confirmStudyPlanTarget(String userId, String targetSchool, String targetMajor, List<String> examSubjects) {
        log.info("study_plan_confirm_target_request userId={} targetSchool={} targetMajor={} examSubjects={}", userId, targetSchool, targetMajor, examSubjects);
        StudyPlanEntity plan = ensureActivePlan(userId);
        plan.setTargetSchool(targetSchool.trim());
        plan.setTargetMajor(targetMajor.trim());
        List<String> normalizedSubjects = examSubjects == null ? List.of() : normalizeSubjects(examSubjects);
        if (!normalizedSubjects.isEmpty()) {
            plan.setExamSubjectsText(String.join("|", normalizedSubjects));
        }
        if (plan.getConfirmedAt() <= 0) {
            plan.setConfirmedAt(clockProvider.now());
        }
        plan.setUpdatedAt(clockProvider.now());
        studyPlanRepository.save(plan);
        authService.syncPlanProfile(userId, plan.getTargetSchool(), plan.getTargetMajor(), splitSubjects(plan.getExamSubjectsText()));
        log.info("study_plan_confirm_target_saved userId={} targetSchool={} targetMajor={} examSubjects={} confirmedAt={}", userId, plan.getTargetSchool(), plan.getTargetMajor(), splitSubjects(plan.getExamSubjectsText()), plan.getConfirmedAt());
        return buildStudyPlanResponse(plan);
    }

    @Transactional
    public StudyPlanResponse importPlanSuggestion(String userId, ImportPlanSuggestionRequest request) {
        log.info(
            "study_plan_import_suggestion_request userId={} targetSchool={} targetMajor={} examSubjects={} globalPlanCount={} phaseCount={} weekCount={}",
            userId,
            request.targetSchool(),
            request.targetMajor(),
            request.examSubjects(),
            request.globalPlan() == null ? 0 : request.globalPlan().size(),
            request.suggestedPhases() == null ? 0 : request.suggestedPhases().size(),
            request.futureWeeks() == null ? 0 : request.futureWeeks().size()
        );
        StudyPlanEntity plan = ensureActivePlan(userId);
        long now = clockProvider.now();
        List<String> subjects = normalizeSubjects(request.examSubjects());

        plan.setTargetSchool(request.targetSchool().trim());
        plan.setTargetMajor(request.targetMajor().trim());
        plan.setCurrentProgress(request.currentProgress().trim());
        plan.setDailyHours(request.dailyHours());
        plan.setExamDate(resolveExamDate(request.examDate()).toString());
        plan.setExamSubjectsText(String.join("|", subjects));
        if (plan.getConfirmedAt() <= 0) {
            plan.setConfirmedAt(now);
        }
        plan.setUpdatedAt(now);
        studyPlanRepository.save(plan);
        authService.syncPlanProfile(userId, plan.getTargetSchool(), plan.getTargetMajor(), subjects);

        replaceGeneratedSuggestionContent(plan, request, subjects, now);
        refreshPlanProgress(plan.getId());
        log.info("study_plan_import_suggestion_saved userId={} planId={} targetSchool={} targetMajor={} examSubjects={}", userId, plan.getId(), plan.getTargetSchool(), plan.getTargetMajor(), subjects);
        return buildStudyPlanResponse(plan);
    }

    @Transactional
    public TaskResponse createTask(String userId, StudyTaskRequest request) {
        StudyPlanEntity plan = ensureActivePlan(userId);
        String date = resolveTaskDate(request.date());
        WeekPhaseLink link = resolveWeekPhaseForDate(plan, LocalDate.parse(date));
        StudyTaskEntity entity = new StudyTaskEntity();
        entity.setId(idGenerator.nextId());
        entity.setUserId(userId);
        entity.setPlanId(plan.getId());
        entity.setPhaseId(link.phaseId());
        entity.setWeekId(link.weekId());
        entity.setTitle(request.title().trim());
        entity.setCompleted(Boolean.TRUE.equals(request.completed()));
        entity.setDate(date);
        entity.setDuration(request.duration());
        entity.setPriority(request.priority());
        entity.setSourceType(StudyPlanSource.MANUAL);
        entity.setSubject(detectSubject(plan.getExamSubjectsText(), request.title()));
        entity.setTaskType(StudyTaskType.PRACTICE);
        entity.setSortOrder(80);
        entity.setCreatedAt(clockProvider.now());
        entity.setUpdatedAt(clockProvider.now());
        studyTaskRepository.save(entity);
        refreshPlanProgress(plan.getId());
        return studyPlanMapper.toTaskResponse(entity);
    }

    @Transactional
    public PhaseResponse createPhase(String userId, StudyPlanPhaseRequest request) {
        StudyPlanEntity plan = ensureActivePlan(userId);
        long now = clockProvider.now();
        StudyPlanPhaseEntity phase = new StudyPlanPhaseEntity();
        phase.setId(idGenerator.nextId());
        phase.setPlanId(plan.getId());
        phase.setName(request.name().trim());
        phase.setStartDate(request.startDate());
        phase.setEndDate(request.endDate());
        phase.setGoal(request.goal().trim());
        phase.setCompletionCriteria(request.completionCriteria().trim());
        phase.setSortOrder(studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(plan.getId()).size() + 1);
        phase.setProgress(request.progress() == null ? 0 : request.progress());
        phase.setSourceType(StudyPlanSource.MANUAL);
        phase.setCreatedAt(now);
        phase.setUpdatedAt(now);
        studyPlanPhaseRepository.save(phase);
        return studyPlanMapper.toPhaseResponse(phase);
    }

    @Transactional
    public PhaseResponse updatePhase(String userId, String phaseId, StudyPlanPhaseRequest request) {
        StudyPlanPhaseEntity phase = loadPhaseForUser(userId, phaseId);
        phase.setName(request.name().trim());
        phase.setStartDate(request.startDate());
        phase.setEndDate(request.endDate());
        phase.setGoal(request.goal().trim());
        phase.setCompletionCriteria(request.completionCriteria().trim());
        phase.setProgress(request.progress() == null ? phase.getProgress() : request.progress());
        phase.setUpdatedAt(clockProvider.now());
        studyPlanPhaseRepository.save(phase);
        return studyPlanMapper.toPhaseResponse(phase);
    }

    @Transactional
    public void deletePhase(String userId, String phaseId) {
        StudyPlanPhaseEntity phase = loadPhaseForUser(userId, phaseId);
        studyTaskRepository.findByPlanIdOrderByDateAscSortOrderAscCreatedAtAsc(phase.getPlanId()).stream()
            .filter(task -> phase.getId().equals(task.getPhaseId()))
            .forEach(task -> {
                task.setPhaseId(null);
                task.setUpdatedAt(clockProvider.now());
                studyTaskRepository.save(task);
            });
        studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc(phase.getPlanId()).stream()
            .filter(week -> phase.getId().equals(week.getPhaseId()))
            .forEach(week -> {
                week.setPhaseId(null);
                week.setUpdatedAt(clockProvider.now());
                studyWeeklyPlanRepository.save(week);
            });
        studyPlanPhaseRepository.delete(phase);
        refreshPlanProgress(phase.getPlanId());
    }

    @Transactional
    public WeeklyPlanResponse createWeeklyPlan(String userId, StudyWeeklyPlanRequest request) {
        StudyPlanEntity plan = ensureActivePlan(userId);
        StudyPlanPhaseEntity phase = resolvePhaseForWeek(plan, request.phaseId(), LocalDate.parse(request.startDate()));
        StudyWeeklyPlanEntity week = new StudyWeeklyPlanEntity();
        week.setId(idGenerator.nextId());
        week.setUserId(userId);
        week.setPlanId(plan.getId());
        week.setPhaseId(phase.getId());
        week.setWeekIndex(studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc(plan.getId()).size() + 1);
        week.setWeekLabel(request.weekLabel().trim());
        week.setStartDate(request.startDate());
        week.setEndDate(request.endDate());
        week.setGoal(request.goal().trim());
        week.setFocus(request.focus().trim());
        week.setSummary(request.summary().trim());
        week.setFocusSubjectsText(String.join("|", normalizeSubjects(request.focusSubjects())));
        week.setSubjectDistributionText(request.subjectDistribution().trim());
        week.setProgress(0);
        week.setStatus(StudyWeekStatus.NOT_STARTED);
        week.setCreatedAt(clockProvider.now());
        week.setUpdatedAt(clockProvider.now());
        studyWeeklyPlanRepository.save(week);
        refreshPlanProgress(plan.getId());
        return studyPlanMapper.toWeeklyPlanResponse(week, List.of());
    }

    @Transactional
    public WeeklyPlanResponse updateWeeklyPlan(String userId, String weekId, StudyWeeklyPlanRequest request) {
        StudyWeeklyPlanEntity week = loadWeekForUser(userId, weekId);
        StudyPlanEntity plan = studyPlanRepository.findById(week.getPlanId())
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Study plan not found"));
        StudyPlanPhaseEntity phase = resolvePhaseForWeek(plan, request.phaseId(), LocalDate.parse(request.startDate()));
        week.setPhaseId(phase.getId());
        week.setWeekLabel(request.weekLabel().trim());
        week.setStartDate(request.startDate());
        week.setEndDate(request.endDate());
        week.setGoal(request.goal().trim());
        week.setFocus(request.focus().trim());
        week.setSummary(request.summary().trim());
        week.setFocusSubjectsText(String.join("|", normalizeSubjects(request.focusSubjects())));
        week.setSubjectDistributionText(request.subjectDistribution().trim());
        week.setUpdatedAt(clockProvider.now());
        studyWeeklyPlanRepository.save(week);
        refreshPlanProgress(plan.getId());
        return studyPlanMapper.toWeeklyPlanResponse(week, buildWeekDailyPlan(week, studyTaskRepository.findByPlanIdOrderByDateAscSortOrderAscCreatedAtAsc(plan.getId())));
    }

    @Transactional
    public TaskResponse updateTask(String userId, String taskId, StudyTaskRequest request) {
        StudyTaskEntity entity = studyTaskRepository.findByIdAndUserId(taskId, userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Study task not found"));
        entity.setTitle(request.title().trim());
        entity.setCompleted(Boolean.TRUE.equals(request.completed()));
        entity.setDate(resolveTaskDate(request.date()));
        entity.setDuration(request.duration());
        entity.setPriority(request.priority());
        entity.setUpdatedAt(clockProvider.now());
        if (entity.getSourceType() == null || entity.getSourceType().isBlank()) {
            entity.setSourceType(StudyPlanSource.MANUAL);
        }
        if ((entity.getSubject() == null || entity.getSubject().isBlank()) && entity.getPlanId() != null) {
            studyPlanRepository.findById(entity.getPlanId())
                .ifPresent(plan -> entity.setSubject(detectSubject(plan.getExamSubjectsText(), entity.getTitle())));
        }
        if (entity.getPlanId() != null) {
            studyPlanRepository.findById(entity.getPlanId()).ifPresent(plan -> {
                WeekPhaseLink link = resolveWeekPhaseForDate(plan, LocalDate.parse(entity.getDate()));
                entity.setWeekId(link.weekId());
                entity.setPhaseId(link.phaseId());
            });
        }
        studyTaskRepository.save(entity);
        if (entity.getPlanId() != null) {
            refreshPlanProgress(entity.getPlanId());
        }
        return studyPlanMapper.toTaskResponse(entity);
    }

    @Transactional
    public void deleteTask(String userId, String taskId) {
        StudyTaskEntity entity = studyTaskRepository.findByIdAndUserId(taskId, userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Study task not found"));
        String planId = entity.getPlanId();
        studyTaskRepository.delete(entity);
        if (planId != null) {
            refreshPlanProgress(planId);
        }
    }

    @Transactional
    public MilestoneResponse createMilestone(String userId, StudyMilestoneRequest request) {
        validateMilestoneCounts(request.subtaskTotal(), request.subtaskDone());
        StudyPlanEntity plan = ensureActivePlan(userId);
        StudyPlanPhaseEntity phase = new StudyPlanPhaseEntity();
        phase.setId(idGenerator.nextId());
        phase.setPlanId(plan.getId());
        phase.setName(request.title().trim());
        phase.setStartDate(LocalDate.now().toString());
        phase.setEndDate(request.deadline());
        phase.setGoal(request.description() == null || request.description().isBlank() ? request.title().trim() : request.description().trim());
        phase.setCompletionCriteria("手动维护的全局计划节点");
        phase.setSortOrder(studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(plan.getId()).size() + 1);
        phase.setProgress(request.progress() == null ? 0 : request.progress());
        phase.setSourceType(StudyPlanSource.MANUAL);
        phase.setCreatedAt(clockProvider.now());
        phase.setUpdatedAt(clockProvider.now());
        studyPlanPhaseRepository.save(phase);
        return toMilestoneResponse(phase, request.subtaskTotal(), request.subtaskDone());
    }

    @Transactional
    public MilestoneResponse updateMilestone(String userId, String milestoneId, StudyMilestoneRequest request) {
        validateMilestoneCounts(request.subtaskTotal(), request.subtaskDone());
        StudyPlanPhaseEntity phase = loadPhaseForUser(userId, milestoneId);
        phase.setName(request.title().trim());
        phase.setGoal(request.description() == null ? "" : request.description().trim());
        phase.setEndDate(request.deadline());
        phase.setProgress(request.progress() == null ? 0 : request.progress());
        phase.setUpdatedAt(clockProvider.now());
        studyPlanPhaseRepository.save(phase);
        return toMilestoneResponse(phase, request.subtaskTotal(), request.subtaskDone());
    }

    @Transactional
    public void deleteMilestone(String userId, String milestoneId) {
        StudyPlanPhaseEntity phase = loadPhaseForUser(userId, milestoneId);
        studyPlanPhaseRepository.delete(phase);
        refreshPlanProgress(phase.getPlanId());
    }

    public Optional<PlanProposal> buildPlanProposal(String userId, String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return Optional.empty();
        }
        PlanProposal base = Optional.ofNullable(planDraftStore.get(userId)).orElseGet(() -> buildPlanProposalFromActivePlan(userId).orElse(null));
        String schoolFromMessage = coalesce(
            capture(userMessage, "(?:目标院校|学校|报考|申请)[:：]?\\s*([A-Za-z\\u4e00-\\u9fa5·（）()]+?(?:大学|学院|学校|研究所))"),
            inferSchoolFromMessage(userMessage)
        );
        String school = sanitizeSchoolName(coalesce(schoolFromMessage, base == null ? null : base.targetSchool()));
        String majorFromMessage = coalesce(
            capture(userMessage, "(?:目标专业|专业)[:：]?\\s*([A-Za-z\\u4e00-\\u9fa5·（）()]+?专业?)"),
            inferMajorFromMessage(userMessage)
        );
        String major = sanitizeMajorName(coalesce(majorFromMessage, base == null ? null : base.targetMajor()));
        String subjectsRaw = capture(userMessage, "(?:考试科目|科目)[:：]?\\s*([A-Za-z0-9\\u4e00-\\u9fa5、，, ]+)");
        List<String> inferredSubjectsFromMessage = inferSubjectsFromMessage(userMessage);
        List<String> subjects = resolvePlanProposalSubjects(userMessage, subjectsRaw, base);
        Integer capturedDailyHours = captureDailyHours(userMessage);
        Integer dailyHours = capturedDailyHours;
        dailyHours = dailyHours != null ? dailyHours : base == null ? DEFAULT_DAILY_HOURS : base.dailyHours();
        if (school == null || school.isBlank() || major == null || major.isBlank() || subjects.isEmpty()) {
            return Optional.empty();
        }
        String capturedProgress = capture(userMessage, "(?:当前进度|进度)[:：]?\\s*(.+)$");
        String progress = capturedProgress;
        if (progress == null || progress.isBlank()) {
            progress = base == null ? "先稳住节奏，再慢慢变强" : base.currentProgress();
        }
        String capturedExamDate = captureExamDate(userMessage);
        String examDate = capturedExamDate;
        examDate = examDate != null ? examDate : base == null ? LocalDate.of(LocalDate.now().getYear(), 12, 21).toString() : base.examDate();
        Integer englishWords = captureEnglishWordsPerDay(userMessage);
        englishWords = englishWords != null ? englishWords : base == null ? 100 : base.englishWordsPerDay();
        Integer readingPassages = captureEnglishReadingPassagesPerDay(userMessage);
        readingPassages = readingPassages != null ? readingPassages : base == null ? 1 : base.englishReadingPassagesPerDay();

        PlanProposal proposal = new PlanProposal(
            school.trim(),
            major.trim(),
            subjects,
            dailyHours,
            progress.trim(),
            examDate,
            englishWords,
            readingPassages,
            schoolFromMessage != null && !schoolFromMessage.isBlank(),
            majorFromMessage != null && !majorFromMessage.isBlank(),
            (subjectsRaw != null && !subjectsRaw.isBlank()) || !inferredSubjectsFromMessage.isEmpty(),
            capturedDailyHours != null,
            capturedProgress != null && !capturedProgress.isBlank(),
            capturedExamDate != null && !capturedExamDate.isBlank()
        );
        planDraftStore.put(userId, proposal);
        return Optional.of(proposal);
    }

    private List<String> resolvePlanProposalSubjects(String userMessage, String subjectsRaw, PlanProposal base) {
        if (subjectsRaw != null) {
            List<String> parsed = normalizeInlineSubjects(subjectsRaw);
            if (!parsed.isEmpty()) {
                return parsed;
            }
        }
        if (base != null && base.examSubjects() != null && !base.examSubjects().isEmpty()) {
            return base.examSubjects();
        }

        List<String> inferred = inferSubjectsFromMessage(userMessage);
        if (!inferred.isEmpty()) {
            return inferred;
        }
        return DEFAULT_EXAM_SUBJECTS;
    }

    private List<String> inferSubjectsFromMessage(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return List.of();
        }

        LinkedHashSet<String> inferred = new LinkedHashSet<>();
        String normalized = simplify(userMessage);
        if (normalized.contains("英语") || normalized.contains("单词") || normalized.contains("阅读") || normalized.contains("翻译") || normalized.contains("作文")) {
            inferred.add("英语");
        }
        if (normalized.contains("政治") || normalized.contains("马原") || normalized.contains("肖") || normalized.contains("时政")) {
            inferred.add("政治");
        }
        if (normalized.contains("数学") || normalized.contains("高数") || normalized.contains("线代") || normalized.contains("概率论")) {
            inferred.add("数学");
        }
        if (normalized.contains("408") || normalized.contains("专业课") || normalized.contains("数据结构")
            || normalized.contains("计算机组成原理") || normalized.contains("计组") || normalized.contains("操作系统")
            || normalized.contains("计算机网络")) {
            inferred.add(normalized.contains("408") ? "408" : "专业课");
        }
        return List.copyOf(inferred);
    }

    public Optional<PlanCandidateProfile> buildCandidateProfile(String userId, String userMessage) {
        PlanProposal base = Optional.ofNullable(planDraftStore.get(userId)).orElseGet(() -> buildPlanProposalFromActivePlan(userId).orElse(null));
        String school = sanitizeSchoolName(coalesce(
            coalesce(
                capture(userMessage, "(?:目标院校|学校|报考|申请)[:：]?\\s*([A-Za-z\\u4e00-\\u9fa5·（）()]+?(?:大学|学院|学校|研究所))"),
                inferSchoolFromMessage(userMessage)
            ),
            base == null ? null : base.targetSchool()
        ));
        String major = sanitizeMajorName(coalesce(
            coalesce(
                capture(userMessage, "(?:目标专业|专业)[:：]?\\s*([A-Za-z\\u4e00-\\u9fa5·（）()]+?专业?)"),
                inferMajorFromMessage(userMessage)
            ),
            base == null ? null : base.targetMajor()
        ));
        String subjectsRaw = capture(userMessage, "(?:考试科目|科目)[:：]?\\s*([A-Za-z0-9\\u4e00-\\u9fa5、，, ]+)");
        List<String> examSubjects = subjectsRaw != null ? normalizeInlineSubjects(subjectsRaw) : base == null ? List.of() : base.examSubjects();

        if ((school == null || school.isBlank() || "待确认院校".equals(school))
            && (major == null || major.isBlank() || "待确认专业".equals(major))) {
            return Optional.empty();
        }

        return Optional.of(new PlanCandidateProfile(
            school == null || school.isBlank() || "待确认院校".equals(school) ? null : school.trim(),
            major == null || major.isBlank() || "待确认专业".equals(major) ? null : major.trim(),
            examSubjects
        ));
    }

    private Optional<PlanProposal> buildPlanProposalFromActivePlan(String userId) {
        return studyPlanRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, StudyPlanStatus.ACTIVE)
            .filter(plan -> plan.getTargetSchool() != null && !plan.getTargetSchool().isBlank())
            .filter(plan -> plan.getTargetMajor() != null && !plan.getTargetMajor().isBlank())
            .map(plan -> new PlanProposal(
                plan.getTargetSchool().trim(),
                plan.getTargetMajor().trim(),
                splitSubjects(plan.getExamSubjectsText()),
                plan.getDailyHours(),
                plan.getCurrentProgress(),
                plan.getExamDate(),
                100,
                1,
                false,
                false,
                false,
                false,
                false,
                false
            ));
    }

    public boolean looksLikeReviewMessage(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }
        String normalized = userMessage.trim();
        if (normalized.contains("目标院校") || normalized.contains("目标专业") || normalized.contains("考试科目")) {
            return false;
        }
        if (normalized.contains("复盘") || normalized.contains("总结") || normalized.contains("回顾")) {
            return true;
        }

        boolean mentionsProgress = normalized.contains("完成") || normalized.contains("背了")
            || normalized.contains("做了") || normalized.contains("复习了") || normalized.contains("刷了")
            || normalized.contains("学了");
        boolean asksForAnalysis = normalized.contains("看看") || normalized.contains("分析")
            || normalized.contains("评估") || normalized.contains("怎么样") || normalized.contains("如何")
            || normalized.contains("咋样");
        return mentionsProgress && asksForAnalysis;
    }

    public boolean hasConfirmedPlan(String userId) {
        return studyPlanRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, StudyPlanStatus.ACTIVE)
            .filter(plan -> StudyPlanStatus.ACTIVE.equals(plan.getStatus()) && plan.getConfirmedAt() > 0)
            .isPresent();
    }

    @Transactional
    public void resetStudyPlan(String userId) {
        studyPlanRepository.findByUserIdAndStatusOrderByCreatedAtDesc(userId, StudyPlanStatus.ACTIVE)
            .forEach(plan -> {
                studyTaskRepository.findByPlanIdOrderByDateAscSortOrderAscCreatedAtAsc(plan.getId()).forEach(studyTaskRepository::delete);
                studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc(plan.getId()).forEach(studyWeeklyPlanRepository::delete);
                studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(plan.getId()).forEach(studyPlanPhaseRepository::delete);
                studyPlanRepository.delete(plan);
            });
        planDraftStore.remove(userId);
        studyPlanProfileRepository.findByUserId(userId).ifPresent(studyPlanProfileRepository::delete);
        authService.syncPlanProfile(userId, "", "", List.of());
        log.info("study_plan_reset_completed userId={} profileCleared=true", userId);
    }

    private StudyPlanResponse buildStudyPlanResponse(StudyPlanEntity plan) {
        List<StudyPlanPhaseEntity> phases = studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(plan.getId());
        List<StudyWeeklyPlanEntity> weeks = studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc(plan.getId());
        List<StudyTaskEntity> tasks = studyTaskRepository.findByPlanIdOrderByDateAscSortOrderAscCreatedAtAsc(plan.getId());

        List<PhaseResponse> phaseResponses = phases.stream().map(studyPlanMapper::toPhaseResponse).toList();
        List<WeeklyPlanResponse> weekResponses = weeks.stream()
            .map(week -> studyPlanMapper.toWeeklyPlanResponse(week, buildWeekDailyPlan(week, tasks)))
            .toList();
        List<TaskResponse> taskResponses = tasks.stream().map(studyPlanMapper::toTaskResponse).toList();
        List<MilestoneResponse> milestoneResponses = phases.stream()
            .map(phase -> toMilestoneResponse(phase, countWeeks(weeks, phase.getId()), countCompletedWeeks(weeks, phase.getId())))
            .toList();
        StudyPlanProfileResponse profileResponse = studyPlanMapper.toProfileResponse(plan);
        StudyPlanMetaResponse planMetaResponse = new StudyPlanMetaResponse(plan.getId(), plan.getVersion(), plan.getStatus());

        return new StudyPlanResponse(planMetaResponse, phaseResponses, taskResponses, milestoneResponses, weekResponses, profileResponse);
    }

    private List<WeeklyPlanDayResponse> buildWeekDailyPlan(StudyWeeklyPlanEntity week, List<StudyTaskEntity> allTasks) {
        List<StudyTaskEntity> weekTasks = allTasks.stream()
            .filter(task -> week.getId().equals(task.getWeekId()))
            .toList();

        LocalDate startDate = LocalDate.parse(week.getStartDate());
        List<WeeklyPlanDayResponse> dailyPlan = new ArrayList<>();
        for (int offset = 0; offset < 7; offset += 1) {
            LocalDate current = startDate.plusDays(offset);
            String date = current.toString();
            List<StudyTaskEntity> dayTasks = weekTasks.stream()
                .filter(task -> date.equals(task.getDate()))
                .toList();

            String focus = dayTasks.stream()
                .filter(task -> StudyTaskType.DAILY_FOCUS.equals(task.getTaskType()))
                .map(StudyTaskEntity::getTitle)
                .findFirst()
                .orElse("");
            List<String> tasks = dayTasks.stream()
                .filter(task -> !StudyTaskType.DAILY_FOCUS.equals(task.getTaskType()))
                .map(StudyTaskEntity::getTitle)
                .toList();
            dailyPlan.add(new WeeklyPlanDayResponse(formatWeekdayLabel(current), focus, tasks));
        }
        return dailyPlan;
    }

    private String formatWeekdayLabel(LocalDate date) {
        return WEEKDAY_LABEL_ORDER.get(date.getDayOfWeek().getValue() - 1);
    }

    private StudyPlanResponse emptyResponse() {
        return new StudyPlanResponse(null, List.of(), List.of(), List.of(), List.of(), null);
    }

    private StudyPlanPhaseEntity savePhase(
        StudyPlanEntity plan,
        String name,
        LocalDate startDate,
        LocalDate endDate,
        String goal,
        String completionCriteria,
        int sortOrder,
        long now
    ) {
        StudyPlanPhaseEntity entity = new StudyPlanPhaseEntity();
        entity.setId(idGenerator.nextId());
        entity.setPlanId(plan.getId());
        entity.setName(name);
        entity.setStartDate(startDate.toString());
        entity.setEndDate(endDate.toString());
        entity.setGoal(goal);
        entity.setCompletionCriteria(completionCriteria);
        entity.setSortOrder(sortOrder);
        entity.setProgress(0);
        entity.setSourceType(StudyPlanSource.GENERATED);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return studyPlanPhaseRepository.save(entity);
    }

    private String buildSubjectDistribution(List<String> subjects) {
        Map<String, Integer> distribution = new LinkedHashMap<>();
        int remaining = 100;
        for (int i = 0; i < subjects.size(); i++) {
            int value = i == 0 ? 30 : Math.max(15, remaining / Math.max(1, subjects.size() - i));
            distribution.put(subjects.get(i), value);
            remaining -= value;
        }
        return distribution.entrySet().stream().map(entry -> entry.getKey() + entry.getValue() + "%").collect(java.util.stream.Collectors.joining(" | "));
    }


    private StudyPlanPhaseEntity resolvePhaseForWeek(StudyPlanEntity plan, String phaseId, LocalDate weekStart) {
        if (phaseId != null && !phaseId.isBlank()) {
            return studyPlanPhaseRepository.findByIdAndPlanId(phaseId, plan.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Study phase not found"));
        }
        return studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(plan.getId())
            .stream()
            .filter(phase -> !weekStart.isBefore(LocalDate.parse(phase.getStartDate())) && !weekStart.isAfter(LocalDate.parse(phase.getEndDate())))
            .findFirst()
            .orElseGet(() -> studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(plan.getId())
                .stream()
                .findFirst()
                .orElseGet(() -> savePhase(plan, "自定义阶段", weekStart, weekStart.plusWeeks(4), "手动维护阶段目标", "可自由调整未来几周安排", 1, clockProvider.now())));
    }

    private StudyPlanEntity ensureActivePlan(String userId) {
        return studyPlanRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(userId, StudyPlanStatus.ACTIVE)
            .orElseGet(() -> createDraftPlan(userId));
    }

    private StudyPlanPhaseEntity loadPhaseForUser(String userId, String phaseId) {
        StudyPlanPhaseEntity phase = studyPlanPhaseRepository.findById(phaseId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Study phase not found"));
        StudyPlanEntity plan = studyPlanRepository.findById(phase.getPlanId())
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Study plan not found"));
        if (!userId.equals(plan.getUserId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Study phase not found");
        }
        return phase;
    }

    private StudyWeeklyPlanEntity loadWeekForUser(String userId, String weekId) {
        StudyWeeklyPlanEntity week = studyWeeklyPlanRepository.findById(weekId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Weekly plan not found"));
        if (!userId.equals(week.getUserId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Weekly plan not found");
        }
        return week;
    }

    private StudyPlanEntity createDraftPlan(String userId) {
        long now = clockProvider.now();
        StudyPlanEntity plan = new StudyPlanEntity();
        plan.setId(idGenerator.nextId());
        plan.setUserId(userId);
        plan.setVersion(nextVersion(userId));
        plan.setStatus(StudyPlanStatus.ACTIVE);
        plan.setTargetSchool("待确认院校");
        plan.setTargetMajor("待确认专业");
        plan.setExamSubjectsText("");
        plan.setDailyHours(4);
        plan.setCurrentProgress("先稳住节奏，再慢慢变强");
        plan.setExamDate(LocalDate.now().plusMonths(8).toString());
        plan.setConfirmedAt(0L);
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);
        studyPlanRepository.save(plan);

        StudyPlanPhaseEntity phase = savePhase(plan, "自定义阶段", LocalDate.now(), LocalDate.now().plusWeeks(4), "手动维护的阶段目标", "可自由添加周计划和任务", 1, now + 1);
        createWeekIfMissing(plan, phase.getId(), LocalDate.now());
        return plan;
    }

    private void replaceGeneratedSuggestionContent(StudyPlanEntity plan, ImportPlanSuggestionRequest request, List<String> subjects, long now) {
        List<StudyPlanPhaseEntity> generatedPhases = studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(plan.getId()).stream()
            .filter(phase -> StudyPlanSource.GENERATED.equals(phase.getSourceType()))
            .toList();
        List<String> generatedPhaseIds = generatedPhases.stream().map(StudyPlanPhaseEntity::getId).toList();

        if (!generatedPhaseIds.isEmpty()) {
            studyTaskRepository.findByPlanIdOrderByDateAscSortOrderAscCreatedAtAsc(plan.getId()).stream()
                .filter(task -> generatedPhaseIds.contains(task.getPhaseId()) || StudyPlanSource.GENERATED.equals(task.getSourceType()))
                .forEach(studyTaskRepository::delete);
            studyWeeklyPlanRepository.findByPlanIdAndPhaseIdInOrderByWeekIndexAscCreatedAtAsc(plan.getId(), generatedPhaseIds)
                .forEach(studyWeeklyPlanRepository::delete);
            generatedPhases.forEach(studyPlanPhaseRepository::delete);
        } else {
            studyTaskRepository.deleteByUserIdAndSourceType(plan.getUserId(), StudyPlanSource.GENERATED);
        }

        List<StudyPlanPhaseEntity> createdPhases = new ArrayList<>();
        for (int index = 0; index < request.suggestedPhases().size(); index += 1) {
            ImportPlanSuggestionRequest.SuggestedPhaseRequest phaseRequest = request.suggestedPhases().get(index);
            StudyPlanPhaseEntity phase = new StudyPlanPhaseEntity();
            phase.setId(idGenerator.nextId());
            phase.setPlanId(plan.getId());
            phase.setName(phaseRequest.title().trim());
            phase.setStartDate(phaseRequest.startDate());
            phase.setEndDate(phaseRequest.endDate());
            phase.setGoal(phaseRequest.goal().trim());
            phase.setCompletionCriteria(String.join("；", phaseRequest.checklist()));
            phase.setSortOrder(index + 1);
            phase.setProgress(0);
            phase.setSourceType(StudyPlanSource.GENERATED);
            phase.setCreatedAt(now + index);
            phase.setUpdatedAt(now + index);
            createdPhases.add(studyPlanPhaseRepository.save(phase));
        }

        LocalDate firstWeekStart = LocalDate.now();
        List<ImportPlanSuggestionRequest.SuggestedWeekRequest> importedWeeks = expandImportedWeeks(
            request.futureWeeks(),
            createdPhases,
            subjects,
            firstWeekStart
        );

        for (int index = 0; index < importedWeeks.size(); index += 1) {
            ImportPlanSuggestionRequest.SuggestedWeekRequest weekRequest = importedWeeks.get(index);
            LocalDate weekStart = firstWeekStart.plusWeeks(index);
            LocalDate weekEnd = weekStart.plusDays(6);
            StudyPlanPhaseEntity relatedPhase = resolveImportedPhaseForWeek(createdPhases, weekStart);

            StudyWeeklyPlanEntity week = new StudyWeeklyPlanEntity();
            week.setId(idGenerator.nextId());
            week.setUserId(plan.getUserId());
            week.setPlanId(plan.getId());
            week.setPhaseId(relatedPhase.getId());
            week.setWeekIndex(index + 1);
            week.setWeekLabel(weekRequest.title().trim());
            week.setStartDate(weekStart.toString());
            week.setEndDate(weekEnd.toString());
            week.setGoal(weekRequest.goal().trim());
            week.setFocus(weekRequest.focus().trim());
            List<String> weekSubjects = deriveWeekSubjects(weekRequest.tasks(), weekRequest.dailyPlan(), subjects);
            week.setSummary((weekRequest.focus().trim() + "；" + String.join("；", weekRequest.tasks())).trim());
            week.setFocusSubjectsText(String.join("|", weekSubjects));
            week.setSubjectDistributionText(buildSubjectDistribution(weekSubjects.isEmpty() ? subjects : weekSubjects));
            week.setProgress(0);
            week.setStatus(StudyWeekStatus.NOT_STARTED);
            week.setCreatedAt(now + 100 + index);
            week.setUpdatedAt(now + 100 + index);
            studyWeeklyPlanRepository.save(week);

            List<ImportPlanSuggestionRequest.SuggestedDayRequest> dailyPlans = completeImportedDailyPlans(
                orderImportedDailyPlans(weekRequest.dailyPlan()),
                weekRequest.tasks()
            );

            int createdTaskCount = 0;
            for (int dayIndex = 0; dayIndex < dailyPlans.size(); dayIndex += 1) {
                ImportPlanSuggestionRequest.SuggestedDayRequest dayRequest = dailyPlans.get(dayIndex);
                String dayFocus = dayRequest.focus() == null ? "" : dayRequest.focus().trim();
                List<String> dayTasks = dayRequest.tasks().stream().map(String::trim).filter(taskTitle -> !taskTitle.isBlank()).toList();
                if (dayFocus.isBlank() && dayTasks.isEmpty()) {
                    continue;
                }
                LocalDate taskDate = weekStart.plusDays(Math.min(dayIndex, 6));
                if (!dayFocus.isBlank()) {
                    StudyTaskEntity focusTask = new StudyTaskEntity();
                    focusTask.setId(idGenerator.nextId());
                    focusTask.setUserId(plan.getUserId());
                    focusTask.setPlanId(plan.getId());
                    focusTask.setPhaseId(relatedPhase.getId());
                    focusTask.setWeekId(week.getId());
                    focusTask.setTitle(dayFocus);
                    focusTask.setCompleted(false);
                    focusTask.setDate(taskDate.toString());
                    focusTask.setDuration(0);
                    focusTask.setPriority(dayIndex <= 1 ? "high" : dayIndex <= 4 ? "medium" : "low");
                    focusTask.setSourceType(StudyPlanSource.GENERATED);
                    focusTask.setSubject(detectSubject(plan.getExamSubjectsText(), dayFocus));
                    focusTask.setTaskType(StudyTaskType.DAILY_FOCUS);
                    focusTask.setSortOrder(10 + dayIndex * 10);
                    focusTask.setCreatedAt(now + 200 + index * 100L + createdTaskCount);
                    focusTask.setUpdatedAt(now + 200 + index * 100L + createdTaskCount);
                    studyTaskRepository.save(focusTask);
                    createdTaskCount += 1;
                }
                int durationPerTask = dayTasks.isEmpty() ? 0 : Math.max(30, Math.round(plan.getDailyHours() * 60f / Math.max(1, dayTasks.size())));
                for (int taskIndex = 0; taskIndex < dayTasks.size(); taskIndex += 1) {
                    StudyTaskEntity task = new StudyTaskEntity();
                    task.setId(idGenerator.nextId());
                    task.setUserId(plan.getUserId());
                    task.setPlanId(plan.getId());
                    task.setPhaseId(relatedPhase.getId());
                    task.setWeekId(week.getId());
                    task.setTitle(dayTasks.get(taskIndex));
                    task.setCompleted(false);
                    task.setDate(taskDate.toString());
                    task.setDuration(durationPerTask);
                    task.setPriority(dayIndex <= 1 ? "high" : dayIndex <= 4 ? "medium" : "low");
                    task.setSourceType(StudyPlanSource.GENERATED);
                    task.setSubject(detectSubject(plan.getExamSubjectsText(), task.getTitle()));
                    task.setTaskType(StudyTaskType.PRACTICE);
                    task.setSortOrder(20 + dayIndex * 10 + taskIndex);
                    task.setCreatedAt(now + 200 + index * 100L + createdTaskCount);
                    task.setUpdatedAt(now + 200 + index * 100L + createdTaskCount);
                    studyTaskRepository.save(task);
                    createdTaskCount += 1;
                }
            }
        }
    }

    private List<ImportPlanSuggestionRequest.SuggestedWeekRequest> expandImportedWeeks(
        List<ImportPlanSuggestionRequest.SuggestedWeekRequest> importedWeeks,
        List<StudyPlanPhaseEntity> phases,
        List<String> subjects,
        LocalDate firstWeekStart
    ) {
        List<ImportPlanSuggestionRequest.SuggestedWeekRequest> safeImportedWeeks = importedWeeks == null ? List.of() : importedWeeks;
        int totalWeeks = Math.max(4, safeImportedWeeks.size());
        List<ImportPlanSuggestionRequest.SuggestedWeekRequest> expanded = new ArrayList<>(totalWeeks);

        for (int index = 0; index < totalWeeks; index += 1) {
            if (index < safeImportedWeeks.size() && safeImportedWeeks.get(index) != null) {
                expanded.add(safeImportedWeeks.get(index));
                continue;
            }

            LocalDate weekStart = firstWeekStart.plusWeeks(index);
            StudyPlanPhaseEntity phase = resolveImportedPhaseForWeek(phases, weekStart);
            expanded.add(buildAutoWeekRequest(phase, subjects, index + 1));
        }

        return expanded;
    }

    private ImportPlanSuggestionRequest.SuggestedWeekRequest buildAutoWeekRequest(
        StudyPlanPhaseEntity phase,
        List<String> subjects,
        int weekNumber
    ) {
        String phaseName = phase.getName() == null || phase.getName().isBlank() ? "当前阶段" : phase.getName().trim();
        String phaseGoal = phase.getGoal() == null || phase.getGoal().isBlank() ? "按当前阶段目标继续推进" : phase.getGoal().trim();
        List<String> tasks = buildAutoWeekTasks(subjects, phaseGoal);

        return new ImportPlanSuggestionRequest.SuggestedWeekRequest(
            "第" + weekNumber + "周",
            "围绕" + phaseName + "继续推进，承接阶段目标并完成本周闭环",
            phaseGoal,
            tasks,
            null
        );
    }

    private List<String> buildAutoWeekTasks(List<String> subjects, String phaseGoal) {
        List<String> normalizedSubjects = subjects == null
            ? List.of()
            : subjects.stream().map(String::trim).filter(subject -> !subject.isBlank()).distinct().toList();
        List<String> tasks = new ArrayList<>();

        for (String subject : normalizedSubjects.stream().limit(3).toList()) {
            tasks.add(subject + "：按阶段目标推进本周内容，并完成一次输出检查");
        }

        if (tasks.isEmpty()) {
            tasks.add("按阶段目标拆出本周最重要的 2 到 3 个执行点");
            tasks.add("安排一次错题回看和薄弱点修补");
        } else {
            tasks.add("围绕“" + phaseGoal + "”做一次进度校准和薄弱点回补");
        }

        if (tasks.size() < 4) {
            tasks.add("周末复盘本周完成情况，并调整下周重点");
        }

        return tasks.stream().limit(4).toList();
    }

    private List<ImportPlanSuggestionRequest.SuggestedDayRequest> orderImportedDailyPlans(
        List<ImportPlanSuggestionRequest.SuggestedDayRequest> dailyPlans
    ) {
        if (dailyPlans == null || dailyPlans.isEmpty()) {
            return dailyPlans;
        }

        Map<Integer, ImportPlanSuggestionRequest.SuggestedDayRequest> labeledDays = new LinkedHashMap<>();
        List<ImportPlanSuggestionRequest.SuggestedDayRequest> unlabeledDays = new ArrayList<>();

        for (ImportPlanSuggestionRequest.SuggestedDayRequest day : dailyPlans) {
            Integer weekdayIndex = resolveWeekdayIndex(day.dayLabel());
            if (weekdayIndex == null || labeledDays.containsKey(weekdayIndex)) {
                unlabeledDays.add(day);
                continue;
            }
            labeledDays.put(weekdayIndex, day);
        }

        if (labeledDays.isEmpty()) {
            return dailyPlans;
        }

        List<ImportPlanSuggestionRequest.SuggestedDayRequest> ordered = new ArrayList<>(dailyPlans.size());
        for (int index = 0; index < WEEKDAY_LABEL_ORDER.size(); index += 1) {
            ImportPlanSuggestionRequest.SuggestedDayRequest labeledDay = labeledDays.get(index);
            if (labeledDay != null) {
                ordered.add(labeledDay);
            } else if (!unlabeledDays.isEmpty()) {
                ordered.add(unlabeledDays.remove(0));
            }
        }
        ordered.addAll(unlabeledDays);
        return ordered;
    }

    private List<ImportPlanSuggestionRequest.SuggestedDayRequest> completeImportedDailyPlans(
        List<ImportPlanSuggestionRequest.SuggestedDayRequest> dailyPlans,
        List<String> weeklyTasks
    ) {
        List<ImportPlanSuggestionRequest.SuggestedDayRequest> fallbackDays = buildFallbackDailyPlan(weeklyTasks);
        if (dailyPlans == null || dailyPlans.isEmpty()) {
            return fallbackDays;
        }

        Map<Integer, ImportPlanSuggestionRequest.SuggestedDayRequest> providedByIndex = new LinkedHashMap<>();
        for (int index = 0; index < dailyPlans.size(); index += 1) {
            ImportPlanSuggestionRequest.SuggestedDayRequest day = dailyPlans.get(index);
            if (day == null) {
                continue;
            }
            Integer weekdayIndex = resolveWeekdayIndex(day.dayLabel());
            int normalizedIndex = weekdayIndex == null ? Math.min(index, WEEKDAY_LABEL_ORDER.size() - 1) : weekdayIndex;
            providedByIndex.putIfAbsent(normalizedIndex, day);
        }

        List<ImportPlanSuggestionRequest.SuggestedDayRequest> completed = new ArrayList<>(WEEKDAY_LABEL_ORDER.size());
        for (int index = 0; index < WEEKDAY_LABEL_ORDER.size(); index += 1) {
            ImportPlanSuggestionRequest.SuggestedDayRequest fallbackDay = fallbackDays.get(index);
            ImportPlanSuggestionRequest.SuggestedDayRequest providedDay = providedByIndex.get(index);
            if (providedDay == null) {
                completed.add(fallbackDay);
                continue;
            }

            String focus = providedDay.focus() == null || providedDay.focus().isBlank() ? fallbackDay.focus() : providedDay.focus().trim();
            List<String> tasks = providedDay.tasks() == null
                ? List.of()
                : providedDay.tasks().stream().map(String::trim).filter(task -> !task.isBlank()).toList();
            if (tasks.isEmpty()) {
                tasks = fallbackDay.tasks();
            }
            completed.add(new ImportPlanSuggestionRequest.SuggestedDayRequest(WEEKDAY_LABEL_ORDER.get(index), focus, tasks));
        }
        return completed;
    }

    private Integer resolveWeekdayIndex(String dayLabel) {
        if (dayLabel == null || dayLabel.isBlank()) {
            return null;
        }

        String normalized = dayLabel.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "周一", "星期一", "礼拜一", "monday", "mon" -> 0;
            case "周二", "星期二", "礼拜二", "tuesday", "tue", "tues" -> 1;
            case "周三", "星期三", "礼拜三", "wednesday", "wed" -> 2;
            case "周四", "星期四", "礼拜四", "thursday", "thu", "thur", "thurs" -> 3;
            case "周五", "星期五", "礼拜五", "friday", "fri" -> 4;
            case "周六", "星期六", "礼拜六", "saturday", "sat" -> 5;
            case "周日", "星期日", "星期天", "礼拜日", "礼拜天", "sunday", "sun" -> 6;
            default -> null;
        };
    }

    private List<ImportPlanSuggestionRequest.SuggestedDayRequest> buildFallbackDailyPlan(List<String> weeklyTasks) {
        List<String> normalizedTasks = weeklyTasks == null
            ? List.of()
            : weeklyTasks.stream().map(String::trim).filter(task -> !task.isBlank()).toList();
        List<String> labels = List.of("周一", "周二", "周三", "周四", "周五", "周六", "周日");
        List<String> focuses = List.of(
            "先把本周主线启动起来",
            "把输入转成输出",
            "继续推进重点内容",
            "中段校准并补薄弱点",
            "做一次综合检查",
            "处理遗留难点",
            "复盘并给下周留缓冲"
        );
        java.util.ArrayList<ImportPlanSuggestionRequest.SuggestedDayRequest> days = new java.util.ArrayList<>();
        for (int dayIndex = 0; dayIndex < labels.size(); dayIndex += 1) {
            String task = normalizedTasks.isEmpty() ? "根据本周目标补充当天可执行任务" : normalizedTasks.get(Math.min(dayIndex, normalizedTasks.size() - 1));
            days.add(new ImportPlanSuggestionRequest.SuggestedDayRequest(labels.get(dayIndex), focuses.get(dayIndex), List.of(task)));
        }
        return days;
    }

    private StudyPlanPhaseEntity resolveImportedPhaseForWeek(List<StudyPlanPhaseEntity> phases, LocalDate weekStart) {
        if (phases.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "No generated phases available for imported weeks");
        }
        LocalDate weekEnd = weekStart.plusDays(6);
        return phases.stream()
            .filter(phase -> {
                LocalDate start = LocalDate.parse(phase.getStartDate());
                LocalDate end = LocalDate.parse(phase.getEndDate());
                return !weekEnd.isBefore(start) && !weekStart.isAfter(end);
            })
            .findFirst()
            .orElseGet(() -> {
                StudyPlanPhaseEntity firstPhase = phases.get(0);
                if (weekStart.isBefore(LocalDate.parse(firstPhase.getStartDate()))) {
                    return firstPhase;
                }
                return phases.stream()
                    .filter(phase -> !weekStart.isBefore(LocalDate.parse(phase.getStartDate())))
                    .reduce((first, second) -> second)
                    .orElse(phases.get(phases.size() - 1));
            });
    }

    private List<String> deriveWeekSubjects(
        List<String> taskTitles,
        List<ImportPlanSuggestionRequest.SuggestedDayRequest> dailyPlans,
        List<String> subjects
    ) {
        LinkedHashSet<String> derived = new LinkedHashSet<>();
        for (String taskTitle : taskTitles) {
            String subject = detectSubject(String.join("|", subjects), taskTitle);
            if (subject != null && !subject.isBlank()) {
                derived.add(subject);
            }
        }
        if (dailyPlans != null) {
            for (ImportPlanSuggestionRequest.SuggestedDayRequest day : dailyPlans) {
                for (String taskTitle : day.tasks()) {
                    String subject = detectSubject(String.join("|", subjects), taskTitle);
                    if (subject != null && !subject.isBlank()) {
                        derived.add(subject);
                    }
                }
            }
        }
        if (derived.isEmpty()) {
            derived.addAll(subjects.stream().limit(2).toList());
        }
        return new ArrayList<>(derived);
    }

    private int nextVersion(String userId) {
        return studyPlanRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
            .mapToInt(StudyPlanEntity::getVersion)
            .max()
            .orElse(0) + 1;
    }

    private void refreshPlanProgress(String planId) {
        List<StudyWeeklyPlanEntity> weeks = studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc(planId);
        List<StudyTaskEntity> tasks = studyTaskRepository.findByPlanIdOrderByDateAscSortOrderAscCreatedAtAsc(planId);
        List<StudyPlanPhaseEntity> phases = studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(planId);

        for (StudyWeeklyPlanEntity week : weeks) {
            List<StudyTaskEntity> weekTasks = tasks.stream()
                .filter(task -> week.getId().equals(task.getWeekId()))
                .filter(task -> !StudyTaskType.DAILY_FOCUS.equals(task.getTaskType()))
                .toList();
            int progress = weekTasks.isEmpty() ? 0 : Math.round((float) weekTasks.stream().filter(StudyTaskEntity::isCompleted).count() * 100 / weekTasks.size());
            week.setProgress(progress);
            week.setStatus(progress >= 100 ? StudyWeekStatus.COMPLETED : progress > 0 ? StudyWeekStatus.IN_PROGRESS : StudyWeekStatus.NOT_STARTED);
            week.setUpdatedAt(clockProvider.now());
            studyWeeklyPlanRepository.save(week);
        }

        for (StudyPlanPhaseEntity phase : phases) {
            List<StudyWeeklyPlanEntity> phaseWeeks = weeks.stream().filter(week -> phase.getId().equals(week.getPhaseId())).toList();
            int progress = phaseWeeks.isEmpty() ? phase.getProgress() : Math.round((float) phaseWeeks.stream().mapToInt(StudyWeeklyPlanEntity::getProgress).sum() / phaseWeeks.size());
            phase.setProgress(progress);
            phase.setUpdatedAt(clockProvider.now());
            studyPlanPhaseRepository.save(phase);
        }

        studyPlanRepository.findById(planId).ifPresent(plan -> {
            plan.setUpdatedAt(clockProvider.now());
            studyPlanRepository.save(plan);
        });
    }

    private WeekPhaseLink resolveWeekPhaseForDate(StudyPlanEntity plan, LocalDate date) {
        List<StudyWeeklyPlanEntity> weeks = studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc(plan.getId());
        for (StudyWeeklyPlanEntity week : weeks) {
            LocalDate start = LocalDate.parse(week.getStartDate());
            LocalDate end = LocalDate.parse(week.getEndDate());
            if (!date.isBefore(start) && !date.isAfter(end)) {
                return new WeekPhaseLink(week.getId(), week.getPhaseId());
            }
        }
        List<StudyPlanPhaseEntity> phases = studyPlanPhaseRepository.findByPlanIdOrderBySortOrderAscCreatedAtAsc(plan.getId());
        String phaseId = phases.isEmpty() ? savePhase(plan, "临时阶段", date, date.plusWeeks(1), "临时承接任务", "手动补充", 1, clockProvider.now()).getId() : phases.get(0).getId();
        StudyWeeklyPlanEntity week = createWeekIfMissing(plan, phaseId, date);
        return new WeekPhaseLink(week.getId(), week.getPhaseId());
    }

    private StudyWeeklyPlanEntity createWeekIfMissing(StudyPlanEntity plan, String phaseId, LocalDate date) {
        LocalDate weekStart = date.with(DayOfWeek.MONDAY);
        LocalDate weekEnd = weekStart.plusDays(6);
        return studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc(plan.getId()).stream()
            .filter(week -> weekStart.toString().equals(week.getStartDate()))
            .findFirst()
            .orElseGet(() -> {
                StudyWeeklyPlanEntity week = new StudyWeeklyPlanEntity();
                week.setId(idGenerator.nextId());
                week.setUserId(plan.getUserId());
                week.setPlanId(plan.getId());
                week.setPhaseId(phaseId);
                week.setWeekIndex(studyWeeklyPlanRepository.findByPlanIdOrderByWeekIndexAscCreatedAtAsc(plan.getId()).size() + 1);
                week.setWeekLabel("第" + week.getWeekIndex() + "周");
                week.setStartDate(weekStart.toString());
                week.setEndDate(weekEnd.toString());
                List<String> planSubjects = splitSubjects(plan.getExamSubjectsText());
                String joinedSubjects = planSubjects.isEmpty() ? "当前核心科目" : String.join("、", planSubjects);
                week.setGoal("围绕" + joinedSubjects + "补充本周任务并承接阶段安排");
                week.setFocus("根据已有阶段目标补充这一周的具体学习内容和任务范围");
                week.setSummary("这个周计划是根据任务日期自动补齐的周视图，后续可继续细化到章节、知识点和题型范围");
                week.setFocusSubjectsText(splitToText(plan.getExamSubjectsText()));
                week.setSubjectDistributionText(buildSubjectDistribution(planSubjects));
                week.setProgress(0);
                week.setStatus(StudyWeekStatus.NOT_STARTED);
                week.setCreatedAt(clockProvider.now());
                week.setUpdatedAt(clockProvider.now());
                return studyWeeklyPlanRepository.save(week);
            });
    }

    private MilestoneResponse toMilestoneResponse(StudyPlanPhaseEntity phase, int subtaskTotal, int subtaskDone) {
        return new MilestoneResponse(
            phase.getId(),
            phase.getName(),
            phase.getGoal(),
            phase.getEndDate(),
            phase.getProgress(),
            subtaskTotal,
            subtaskDone,
            phase.getSourceType()
        );
    }

    private int countWeeks(List<StudyWeeklyPlanEntity> weeks, String phaseId) {
        return (int) weeks.stream().filter(week -> phaseId.equals(week.getPhaseId())).count();
    }

    private int countCompletedWeeks(List<StudyWeeklyPlanEntity> weeks, String phaseId) {
        return (int) weeks.stream().filter(week -> phaseId.equals(week.getPhaseId()) && StudyWeekStatus.COMPLETED.equals(week.getStatus())).count();
    }

    private List<String> prioritizeSubjects(List<String> subjects) {
        List<String> ordered = new ArrayList<>(subjects);
        ordered.sort(Comparator.comparingInt(subject -> {
            if (subject.contains("英语")) {
                return 0;
            }
            if (subject.contains("数学")) {
                return 1;
            }
            if (subject.contains("专业")) {
                return 2;
            }
            if (subject.contains("政治")) {
                return 3;
            }
            return 4;
        }));
        return ordered;
    }

    private boolean reviewMentionsTask(String review, String title) {
        String normalizedReview = simplify(review);
        String normalizedTitle = simplify(title);
        return normalizedReview.contains(normalizedTitle)
            || normalizedTitle.length() >= 6 && normalizedReview.contains(normalizedTitle.substring(0, 6));
    }

    private boolean alreadyCoveredByTask(String clause, List<StudyTaskEntity> tasks, Set<String> matchedTaskIds) {
        String normalizedClause = simplify(clause);
        if (normalizedClause.isBlank()) {
            return true;
        }
        return tasks.stream().anyMatch(task -> matchedTaskIds.contains(task.getId()) || reviewMentionsTask(clause, task.getTitle()));
    }

    private List<String> extractReviewClauses(String review) {
        Set<String> clauses = new LinkedHashSet<>();
        for (String rawClause : REVIEW_CLAUSE_SPLIT_PATTERN.split(review)) {
            String clause = rawClause.trim();
            if (clause.isBlank() || !ACTION_PATTERN.matcher(clause).find()) {
                continue;
            }
            clauses.add(abbreviate(clause, 40));
        }
        return new ArrayList<>(clauses);
    }

    private void validateMilestoneCounts(int total, int done) {
        if (done > total) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "subtaskDone: must be less than or equal to subtaskTotal");
        }
    }

    private String resolveTaskDate(String date) {
        if (date == null || date.isBlank()) {
            return LocalDate.now().toString();
        }
        return date;
    }

    private List<String> normalizeSubjects(List<String> examSubjects) {
        return examSubjects.stream().map(String::trim).filter(value -> !value.isBlank()).distinct().toList();
    }

    private LocalDate resolveExamDate(String examDateValue) {
        if (examDateValue == null || examDateValue.isBlank()) {
            return LocalDate.of(LocalDate.now().getYear(), 12, 21);
        }
        return LocalDate.parse(examDateValue);
    }

    private Integer captureDailyHours(String userMessage) {
        Matcher matcher = DAILY_HOURS_PATTERN.matcher(userMessage);
        if (matcher.find()) {
            return Integer.parseInt(matcher.group(1));
        }

        Matcher zhMatcher = DAILY_HOURS_ZH_PATTERN.matcher(userMessage);
        if (!zhMatcher.find()) {
            return null;
        }

        return parseChineseNumber(zhMatcher.group(1));
    }

    private Integer parseChineseNumber(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String normalized = input.trim().replace('两', '二');
        if ("十".equals(normalized)) {
            return 10;
        }
        if (normalized.contains("十")) {
            String[] parts = normalized.split("十", -1);
            int tens = parts[0].isBlank() ? 1 : chineseDigit(parts[0].charAt(0));
            int ones = parts.length < 2 || parts[1].isBlank() ? 0 : chineseDigit(parts[1].charAt(0));
            return tens * 10 + ones;
        }
        if (normalized.length() == 1) {
            return chineseDigit(normalized.charAt(0));
        }
        return null;
    }

    private int chineseDigit(char value) {
        return switch (value) {
            case '零' -> 0;
            case '一' -> 1;
            case '二' -> 2;
            case '三' -> 3;
            case '四' -> 4;
            case '五' -> 5;
            case '六' -> 6;
            case '七' -> 7;
            case '八' -> 8;
            case '九' -> 9;
            default -> 0;
        };
    }

    private String captureExamDate(String userMessage) {
        Matcher matcher = EXAM_DATE_PATTERN.matcher(userMessage);
        if (!matcher.find()) {
            return null;
        }
        return matcher.group(1);
    }

    private Integer captureEnglishWordsPerDay(String userMessage) {
        Matcher matcher = ENGLISH_WORDS_PATTERN.matcher(userMessage);
        if (!matcher.find()) {
            return null;
        }
        return Integer.parseInt(matcher.group(1));
    }

    private Integer captureEnglishReadingPassagesPerDay(String userMessage) {
        Matcher matcher = ENGLISH_READING_PATTERN.matcher(userMessage);
        if (!matcher.find()) {
            return null;
        }
        return Integer.parseInt(matcher.group(1));
    }

    private List<String> normalizeInlineSubjects(String subjectsRaw) {
        return Arrays.stream(subjectsRaw.split("[、，,/]"))
            .map(String::trim)
            .filter(value -> !value.isBlank())
            .distinct()
            .toList();
    }

    private String inferSchoolFromMessage(String userMessage) {
        String school = capture(userMessage, "(?:报考|考|申请)\\s*([A-Za-z\\u4e00-\\u9fa5·（）()]+?(?:大学|学院|学校|研究所))");
        if (school != null) {
            return school;
        }
        school = capture(userMessage, "([A-Za-z\\u4e00-\\u9fa5·（）()]+?(?:大学|学院|学校|研究所))\\s*[A-Za-z\\u4e00-\\u9fa5·（）()]*?专业");
        if (school != null) {
            return school;
        }
        return capture(userMessage, "([A-Za-z\\u4e00-\\u9fa5·（）()]+?(?:大学|学院|学校|研究所))");
    }

    private String inferMajorFromMessage(String userMessage) {
        String major = capture(userMessage, "(?:大学|学院|学校|研究所)\\s*([A-Za-z\\u4e00-\\u9fa5·（）()]+?专业)");
        if (major != null) {
            return major;
        }
        return capture(userMessage, "([A-Za-z\\u4e00-\\u9fa5·（）()]+?专业)");
    }

    private String sanitizeSchoolName(String school) {
        if (school == null) {
            return null;
        }
        return school
            .replaceFirst("^(?:请帮我(?:做一个|制定|整理)?|帮我(?:做一个|制定|整理|看看)?|我想(?:报考|申请)?|想报考|想申请|报考|申请)+", "")
            .trim();
    }

    private String sanitizeMajorName(String major) {
        if (major == null) {
            return null;
        }
        return major
            .replaceFirst("^(?:请帮我(?:做一个|制定|整理)?|帮我(?:做一个|制定|整理|看看)?|我想(?:报考|申请)?|想报考|想申请)+", "")
            .trim();
    }

    private String capture(String input, String regex) {
        Matcher matcher = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(input);
        if (!matcher.find()) {
            return null;
        }
        return matcher.group(1);
    }

    private String coalesce(String preferred, String fallback) {
        return preferred == null || preferred.isBlank() ? fallback : preferred;
    }

    private String simplify(String value) {
        return value == null ? "" : value.replaceAll("[^A-Za-z0-9\\u4e00-\\u9fa5]", "").toLowerCase(Locale.ROOT);
    }

    private String abbreviate(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private List<String> splitSubjects(String subjectText) {
        if (subjectText == null || subjectText.isBlank()) {
            return List.of();
        }
        return Arrays.stream(subjectText.split("\\|"))
            .map(String::trim)
            .filter(value -> !value.isBlank())
            .toList();
    }

    private String splitToText(String subjectText) {
        return String.join("|", splitSubjects(subjectText));
    }

    private String detectSubject(String subjectText, String title) {
        for (String subject : splitSubjects(subjectText)) {
            if (matchesSubjectAlias(subject, title)) {
                return subject;
            }
        }
        return "";
    }

    private boolean matchesSubjectAlias(String subject, String title) {
        String normalizedSubject = simplify(subject);
        String normalizedTitle = simplify(title);
        if (normalizedSubject.isBlank() || normalizedTitle.isBlank()) {
            return false;
        }
        if (normalizedTitle.contains(normalizedSubject)) {
            return true;
        }
        if (normalizedSubject.contains("英语")) {
            return normalizedTitle.contains("英语") || normalizedTitle.contains("单词") || normalizedTitle.contains("阅读") || normalizedTitle.contains("翻译") || normalizedTitle.contains("作文");
        }
        if (normalizedSubject.contains("数学")) {
            return normalizedTitle.contains("数学") || normalizedTitle.contains("高数") || normalizedTitle.contains("线代") || normalizedTitle.contains("概率论");
        }
        if (normalizedSubject.contains("408") || normalizedSubject.contains("专业课")) {
            return normalizedTitle.contains("408") || normalizedTitle.contains("专业课") || normalizedTitle.contains("数据结构")
                || normalizedTitle.contains("计算机组成原理") || normalizedTitle.contains("计组")
                || normalizedTitle.contains("操作系统") || normalizedTitle.contains("计算机网络");
        }
        if (normalizedSubject.contains("政治")) {
            return normalizedTitle.contains("政治");
        }
        return false;
    }

    public record PlanProposal(
        String targetSchool,
        String targetMajor,
        List<String> examSubjects,
        int dailyHours,
        String currentProgress,
        String examDate,
        int englishWordsPerDay,
        int englishReadingPassagesPerDay,
        boolean explicitTargetSchool,
        boolean explicitTargetMajor,
        boolean explicitExamSubjects,
        boolean explicitDailyHours,
        boolean explicitCurrentProgress,
        boolean explicitExamDate
    ) {
    }

    public record PlanCandidateProfile(
        String targetSchool,
        String targetMajor,
        List<String> examSubjects
    ) {
    }

    private record WeekPhaseLink(String weekId, String phaseId) {
    }
}
