export type Locale = 'en' | 'zh'

interface Copy<T> {
  en: T
  zh: T
}

export interface AppCopy {
  nav: {
    home: string
    chat: string
    studyPlan: string
    mood: string
    backHome: string
  }
  dashboard: {
    title: string
    subtitle: string
    online: string
    offline: string
    streakLabel: string
    days: string
    checkInTooltip: string
    checkedTooltip: string
    todayChecked: string
  }
  chat: {
    title: string
    newChat: string
    deleteChat: string
    placeholder: string
    send: string
    stop: string
    emptyTitle: string
    emptySubtitle: string
    quickQuestions: string[]
    justNow: string
    minutesAgo: string
    hoursAgo: string
    yesterday: string
    daysAgo: string
    candidateProfileTitle: string
    candidateProfileDescription: string
    syncProfile: string
    syncingProfile: string
    syncProfileSuccess: string
    syncProfileFailure: string
    syncProfileFallback: string
    planSuggestionTitle: string
    planSuggestionDescription: string
    globalPlan: string
    nextWeeks: string
    reviewTitle: string
    reviewDescription: string
    strengths: string
    risks: string
    nextSteps: string
  }
  studyPlan: {
    title: string
    daily: string
    weekly: string
    global: string
    phases: string
    addPhase: string
    editPhase: string
    phaseName: string
    phaseGoal: string
    phaseCriteria: string
    phaseStartDate: string
    phaseEndDate: string
    noPhases: string
    clearPlan: string
    clearPlanConfirm: string
    addTask: string
    addTaskPlaceholder: string
    duration: string
    priority: string
    high: string
    medium: string
    low: string
    noTasks: string
    addMilestone: string
    milestoneTitle: string
    milestoneTitlePlaceholder: string
    milestoneDesc: string
    milestoneDescPlaceholder: string
    milestoneDeadline: string
    milestones: string
    noMilestones: string
    daysLeft: string
    overdue: string
    subtasks: string
    progress: string
    motto: string
    mottoPlaceholder: string
  }
  mood: {
    title: string
    subtitle: string
    comingSoon: string
    welcomeTitle: string
    welcomeSubtitle: string
    quickSuggestions: string[]
    placeholder: string
    send: string
    stop: string
    newSession: string
    allMoods: string
    moodHappy: string
    moodAnxious: string
    moodStressed: string
    moodConfused: string
    moodNeutral: string
    timelineTitle: string
    noRecords: string
    analysisTitle: string
    trendImproving: string
    trendStable: string
    trendDeclining: string
    stressLevel: string
    commonTriggers: string
    studySuggestions: string
    suggestionMethod: string
    suggestionSchedule: string
    suggestionPriority: string
    suggestionRest: string
    noSuggestions: string
    deleteSession: string
    insightTitle: string
    insightCompletedRate: string
    insightStudyHours: string
    insightTasks: string
    insightStreak: string
  }
  common: {
    cancel: string
    confirm: string
    delete: string
  }
}

const copy: Copy<AppCopy> = {
  en: {
    nav: {
      home: 'Home',
      chat: 'AI Chat',
      studyPlan: 'Study Plan',
      mood: 'Mood',
      backHome: 'Back to Home',
    },
    dashboard: {
      title: 'Kaoyan Companion',
      subtitle: 'Your AI Study Assistant',
      online: 'Online',
      offline: 'Offline',
      streakLabel: 'Review Streak',
      days: 'days',
      checkInTooltip: 'Study reviewed today',
      checkedTooltip: 'Completed review',
      todayChecked: 'Review completed today!',
    },
    chat: {
      title: 'AI Chat',
      newChat: '+ New Chat',
      deleteChat: 'Delete',
      placeholder: 'Ask me anything about your exam prep...',
      send: 'Send',
      stop: 'Stop',
      emptyTitle: 'Hello! I\'m your Kaoyan AI Assistant',
      emptySubtitle: 'How can I help you today?',
      quickQuestions: ['Which school should I choose for CS?', 'Give me a study plan suggestion', 'I want a review'],
      justNow: 'just now',
      minutesAgo: 'min ago',
      hoursAgo: 'h ago',
      yesterday: 'yesterday',
      daysAgo: 'days ago',
      candidateProfileTitle: 'Confirmed target recommendation',
      candidateProfileDescription: 'Sync this confirmed target school and major to your dashboard profile.',
      syncProfile: 'Sync to profile',
      syncingProfile: 'Syncing...',
      syncProfileSuccess: 'Target school and major have been synced to your profile.',
      syncProfileFailure: 'Failed to sync target school and major. Chat has not been affected.',
      syncProfileFallback: 'Profile service is unavailable for now. The target school and major were saved locally and will show on your dashboard.',
      planSuggestionTitle: 'Plan suggestion',
      planSuggestionDescription: 'This matches the study plan page structure: one global plan and several upcoming weeks. Use it as guidance, then adjust your plan page manually.',
      globalPlan: 'Global plan',
      nextWeeks: 'Upcoming weeks',
      reviewTitle: 'Smart review',
      reviewDescription: 'This review reads your real study plan data and evaluates it from three angles.',
      strengths: 'What went well',
      risks: 'Main risks',
      nextSteps: 'Next suggestions',
    },
    studyPlan: {
      title: 'Study Plan',
      daily: 'Daily',
      weekly: 'Weekly',
      global: 'Global',
      phases: 'Stages',
      addPhase: '+ Add Stage',
      editPhase: 'Edit stage',
      phaseName: 'Stage name',
      phaseGoal: 'Stage goal',
      phaseCriteria: 'Completion criteria',
      phaseStartDate: 'Start date',
      phaseEndDate: 'End date',
      noPhases: 'No stages yet. Build your long-term roadmap first.',
      clearPlan: 'Clear study plan',
      clearPlanConfirm: 'Clear all current study plan data? This cannot be undone.',
      addTask: 'Add Task',
      addTaskPlaceholder: 'What do you need to study?',
      duration: 'Duration',
      priority: 'Priority',
      high: 'High',
      medium: 'Medium',
      low: 'Low',
      noTasks: 'No tasks for this day. Add one above!',
      addMilestone: '+ Add Milestone',
      milestoneTitle: 'Title',
      milestoneTitlePlaceholder: 'e.g., Finish Data Structures',
      milestoneDesc: 'Description',
      milestoneDescPlaceholder: 'Details about this goal...',
      milestoneDeadline: 'Deadline',
      milestones: 'Milestones',
      noMilestones: 'No milestones yet. Set your long-term goals!',
      daysLeft: 'days left',
      overdue: 'Overdue',
      subtasks: 'Subtasks',
      progress: 'Progress',
      motto: 'Motto',
      mottoPlaceholder: 'Write a short line that keeps you going',
    },
    mood: {
      title: 'Mood Journal',
      subtitle: 'Record your feelings and relieve stress',
      comingSoon: 'Coming Soon',
      welcomeTitle: 'Welcome to Your Mood Space',
      welcomeSubtitle: 'Express freely — this is your safe space',
      quickSuggestions: [
        'I feel anxious about the upcoming exam...',
        'I studied for 8 hours today but feel inefficient',
        "I'm confused about which direction to take",
        "I'm feeling good about my progress!",
      ],
      placeholder: 'Share how you are feeling right now...',
      send: 'Send',
      stop: 'Stop',
      newSession: '+ New Session',
      allMoods: 'All',
      moodHappy: 'Happy',
      moodAnxious: 'Anxious',
      moodStressed: 'Stressed',
      moodConfused: 'Confused',
      moodNeutral: 'Neutral',
      timelineTitle: 'Mood Timeline',
      noRecords: 'No mood records yet. Start sharing!',
      analysisTitle: 'Mood Analysis',
      trendImproving: 'Improving',
      trendStable: 'Stable',
      trendDeclining: 'Declining',
      stressLevel: 'Stress Level',
      commonTriggers: 'Common Triggers',
      studySuggestions: 'Study Suggestions',
      suggestionMethod: 'Method',
      suggestionSchedule: 'Schedule',
      suggestionPriority: 'Priority',
      suggestionRest: 'Rest',
      noSuggestions: 'Record more moods to get personalized suggestions',
      deleteSession: 'Delete',
      insightTitle: 'Study Insights',
      insightCompletedRate: 'Completion Rate',
      insightStudyHours: 'Study Hours',
      insightTasks: 'Total Tasks',
      insightStreak: 'Current Streak',
    },
    common: {
      cancel: 'Cancel',
      confirm: 'Confirm',
      delete: 'Delete',
    },
  },
  zh: {
    nav: {
      home: '首页',
      chat: 'AI 聊天',
      studyPlan: '学习规划',
      mood: '情绪树洞',
      backHome: '返回首页',
    },
    dashboard: {
      title: '考研伴侣',
      subtitle: '你的 AI 备考助手',
      online: '在线',
      offline: '离线',
      streakLabel: '连续复习',
      days: '天',
      checkInTooltip: '今日已复习',
      checkedTooltip: '已完成复习',
      todayChecked: '今日复习已完成！',
    },
    chat: {
      title: 'AI 聊天',
      newChat: '+ 新对话',
      deleteChat: '删除',
      placeholder: '输入你的考研问题...',
      send: '发送',
      stop: '停止',
      emptyTitle: '你好！我是你的考研 AI 助手',
      emptySubtitle: '有什么我可以帮助你的吗？',
      quickQuestions: ['计算机专业选哪个学校好？', '给我一版学习规划建议', '我要复盘'],
      justNow: '刚刚',
      minutesAgo: '分钟前',
      hoursAgo: '小时前',
      yesterday: '昨天',
      daysAgo: '天前',
      candidateProfileTitle: '已确认的目标建议',
      candidateProfileDescription: '可将这条已确认的目标院校和专业同步到首页个人资料面板。',
      syncProfile: '同步到个人资料',
      syncingProfile: '同步中...',
      syncProfileSuccess: '目标院校和专业已同步到个人资料。',
      syncProfileFailure: '同步目标院校和专业失败，但聊天未受影响。',
      syncProfileFallback: '资料服务暂时不可用，目标院校和专业已先保存到本地，并会显示在首页个人面板。',
      planSuggestionTitle: '学习规划建议',
      planSuggestionDescription: '这份建议和学习规划页结构一致，包含全局计划和未来几周计划。它只做参考，不会替你写入计划。',
      globalPlan: '全局计划',
      nextWeeks: '未来几周',
      reviewTitle: '智能复盘',
      reviewDescription: '这次复盘读取的是学习规划页真实数据，并从三个角度给出评价。',
      strengths: '做得好的地方',
      risks: '当前风险',
      nextSteps: '后续建议',
    },
    studyPlan: {
      title: '学习规划',
      daily: '日计划',
      weekly: '周计划',
      global: '全局计划',
      phases: '阶段',
      addPhase: '+ 添加阶段',
      editPhase: '编辑阶段',
      phaseName: '阶段名称',
      phaseGoal: '阶段目标',
      phaseCriteria: '完成标准',
      phaseStartDate: '开始日期',
      phaseEndDate: '结束日期',
      noPhases: '还没有阶段，先搭出你的长期路线吧！',
      clearPlan: '清空学习规划',
      clearPlanConfirm: '确认清空当前所有学习规划数据吗？此操作无法撤销。',
      addTask: '添加任务',
      addTaskPlaceholder: '今天要学什么？',
      duration: '时长',
      priority: '优先级',
      high: '高',
      medium: '中',
      low: '低',
      noTasks: '今天还没有任务，添加一个吧！',
      addMilestone: '+ 添加里程碑',
      milestoneTitle: '标题',
      milestoneTitlePlaceholder: '例如：完成数据结构',
      milestoneDesc: '描述',
      milestoneDescPlaceholder: '关于这个目标的详细信息...',
      milestoneDeadline: '截止日期',
      milestones: '里程碑',
      noMilestones: '还没有里程碑，设定你的长期目标吧！',
      daysLeft: '天后截止',
      overdue: '已过期',
      subtasks: '子任务',
      progress: '进度',
      motto: '座右铭',
      mottoPlaceholder: '写一句能提醒自己坚持下去的话',
    },
    mood: {
      title: '情绪树洞',
      subtitle: '记录你的心情，释放你的压力',
      comingSoon: '即将上线',
      welcomeTitle: '欢迎来到你的情绪空间',
      welcomeSubtitle: '自由倾诉——这是你安全的树洞',
      quickSuggestions: [
        '我对即将到来的考试感到焦虑……',
        '今天学了8个小时但感觉效率很低',
        '我对未来的方向感到迷茫',
        '我对目前的进步感到满意！',
      ],
      placeholder: '分享你现在的心情...',
      send: '发送',
      stop: '停止',
      newSession: '+ 新记录',
      allMoods: '全部',
      moodHappy: '开心',
      moodAnxious: '焦虑',
      moodStressed: '压力大',
      moodConfused: '困惑',
      moodNeutral: '平静',
      timelineTitle: '情绪时间线',
      noRecords: '还没有情绪记录，开始倾诉吧！',
      analysisTitle: '情绪分析',
      trendImproving: '好转中',
      trendStable: '稳定',
      trendDeclining: '下降中',
      stressLevel: '压力指数',
      commonTriggers: '常见触发因素',
      studySuggestions: '学习建议',
      suggestionMethod: '方法',
      suggestionSchedule: '时间',
      suggestionPriority: '优先级',
      suggestionRest: '休息',
      noSuggestions: '记录更多心情以获得个性化建议',
      deleteSession: '删除',
      insightTitle: '学习洞察',
      insightCompletedRate: '完成率',
      insightStudyHours: '学习时长',
      insightTasks: '总任务数',
      insightStreak: '连续打卡',
    },
    common: {
      cancel: '取消',
      confirm: '确认',
      delete: '删除',
    },
  },
}

export function getCopy(locale: Locale): AppCopy {
  return copy[locale]
}
