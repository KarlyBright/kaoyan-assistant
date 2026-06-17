import type { Locale } from '../lib/copy'
import type { CheckInRecord, Task } from '../lib/types'

const mockResponses: Record<Locale, string[]> = {
  en: [
    `## School Recommendation\n\nBased on your situation, here are my recommendations:\n\n### 🎯 Stretch Schools\n- **Zhejiang University** - Strong CS program, competitive but fair\n- **Shanghai Jiao Tong** - Excellent reputation, fair interview process\n\n### ✅ Safe Schools\n- **Southeast University** - Strong engineering, reasonable acceptance rate\n- **Nankai University** - Solid CS department, welcoming to all backgrounds\n\n### 🛡️ Backup Schools\n- **Nanjing University of Posts and Telecommunications** - Good CS, higher acceptance\n- **Hangzhou Dianzi University** - Strong tech focus, easier admission\n\n> *Note: All recommendations are based on historical data. Verify current requirements.*`,
    `## Study Plan Generated\n\nBased on your situation, here's your personalized plan:\n\n### Daily Schedule (4 hours/day)\n\n| Time | Subject | Task |\n|------|---------|------|\n| Morning (2h) | English | Vocabulary + Reading |\n| Afternoon (2h) | CS | Data Structures + Algorithms |\n\n### Weekly Goals\n1. **Week 1**: Review Chapters 1-3, memorize 300 words\n2. **Week 2**: Practice linked lists, start sorting algorithms\n3. **Week 3**: Trees & graphs, mock reading comprehension\n4. **Week 4**: Comprehensive review, timed practice\n\n\`\`\`\nPriority order: Weak areas > New topics > Review\n\`\`\`\n\nLet me know if you'd like me to adjust anything!`,
    `## English Exam Preparation Tips\n\nHere's a systematic approach:\n\n### Vocabulary Strategy\n- **Target**: 5,500 words (core + extension)\n- **Method**: Spaced repetition, 50 new words/day\n- **Review**: Use Ebbinghaus curve (1-2-4-7-15 day intervals)\n\n### Reading Comprehension\n- Practice **2 passages/day** minimum\n- Focus on: main idea, detail, inference, vocabulary-in-context\n- Time limit: 15-18 minutes per passage\n\n### Writing\n- Memorize **10 templates** for different essay types\n- Practice **1 essay/week** with peer review\n- Key structures: cause-effect, comparison, problem-solution\n\n### Translation\n- Practice daily with past exam papers\n- Focus on sentence structure conversion (English ↔ Chinese)\n\n*Consistency is key! Even 30 minutes daily beats 5 hours once a week.*`,
    `That's a great question! Let me help you think through this.\n\nBased on your background, I'd recommend:\n\n1. **Start with fundamentals** - Make sure your foundation is solid\n2. **Set realistic milestones** - Break your goal into weekly achievable targets\n3. **Practice consistently** - Daily practice is more effective than cramming\n4. **Track your progress** - Use the study plan feature to monitor completion\n\nWould you like me to create a more detailed plan for your specific situation?`,
  ],
  zh: [
    `## 院校推荐\n\n根据你的情况，我的推荐如下：\n\n### 🎯 冲刺院校\n- **浙江大学** - 计算机强校，复试公平\n- **上海交通大学** - 名校光环，面试规范\n\n### ✅ 稳妥院校\n- **东南大学** - 工科强校，录取率合理\n- **南开大学** - 计算机实力不俗，对双非友好\n\n### 🛡️ 保底院校\n- **南京邮电大学** - 计算机不错，录取率较高\n- **杭州电子科技大学** - 技术导向强，难度适中\n\n> *以上推荐基于历史数据分析，请以最新招生简章为准。*`,
    `## 学习计划已生成\n\n根据你的情况，为你定制了以下计划：\n\n### 每日安排（4小时/天）\n\n| 时间 | 科目 | 内容 |\n|------|------|------|\n| 上午（2h） | 英语 | 词汇 + 阅读 |\n| 下午（2h） | 计算机 | 数据结构 + 算法 |\n\n### 每周目标\n1. **第1周**：复习1-3章，背300个单词\n2. **第2周**：链表练习，开始排序算法\n3. **第3周**：树与图，阅读理解练习\n4. **第4周**：综合复习，限时训练\n\n\`\`\`\n优先级：薄弱环节 > 新内容 > 复习回顾\n\`\`\`\n\n有需要调整的地方随时告诉我！`,
    `## 考研英语备考指南\n\n系统化备考方案如下：\n\n### 词汇策略\n- **目标**：5500词（核心+扩展）\n- **方法**：间隔重复法，每天50个新词\n- **复习**：艾宾浩斯曲线（1-2-4-7-15天间隔）\n\n### 阅读理解\n- 每天至少练习 **2篇** 阅读\n- 重点关注：主旨、细节、推断、词义题\n- 时间控制：每篇15-18分钟\n\n### 写作\n- 熟背 **10个模板**（不同题型）\n- 每周 **1篇作文** 练习\n- 常用结构：因果、对比、问题-解决\n\n### 翻译\n- 每天练习历年真题翻译\n- 重点：句型转换（英译中、中译英）\n\n*坚持就是胜利！每天30分钟胜过一周突击5小时。*`,
    `很好的问题！让我来帮你分析一下。\n\n根据你的情况，我建议：\n\n1. **打好基础** - 确保基本功扎实\n2. **设定里程碑** - 将目标分解为每周可达成的任务\n3. **持续练习** - 每天练习比突击更有效\n4. **追踪进度** - 使用学习规划功能监控完成情况\n\n需要我为你的具体情况制定更详细的计划吗？`,
  ],
}

export async function* mockAIStream(
  userMessage: string,
  locale: Locale,
): AsyncGenerator<string, void, unknown> {
  const responses = mockResponses[locale]

  let responseText: string
  if (userMessage.includes('学校') || userMessage.includes('school') || userMessage.includes('择校') || userMessage.includes('CS')) {
    responseText = responses[0]
  } else if (userMessage.includes('计划') || userMessage.includes('plan') || userMessage.includes('安排') || userMessage.includes('schedule')) {
    responseText = responses[1]
  } else if (userMessage.includes('英语') || userMessage.includes('english') || userMessage.includes('备考') || userMessage.includes('准备')) {
    responseText = responses[2]
  } else {
    responseText = responses[3]
  }

  // Simulate initial delay
  await new Promise((resolve) => setTimeout(resolve, 500))

  // Stream character by character in small chunks
  const chunkSize = 3
  for (let i = 0; i < responseText.length; i += chunkSize) {
    await new Promise((resolve) => setTimeout(resolve, 20))
    yield responseText.slice(i, i + chunkSize)
  }
}

// ── Mood-specific AI stream ──

interface MoodContext {
  checkIns: CheckInRecord[]
  tasks: Task[]
}

function detectMoodType(text: string): 'anxious' | 'stressed' | 'confused' | 'happy' | 'neutral' {
  const lower = text.toLowerCase()
  if (lower.includes('焦虑') || lower.includes('anxious') || lower.includes('worry') || lower.includes('紧张') || lower.includes('nervous')) {
    return 'anxious'
  }
  if (lower.includes('压力') || lower.includes('stress') || lower.includes('累') || lower.includes('tired') || lower.includes('busy') || lower.includes('overwhelm') || lower.includes('忙')) {
    return 'stressed'
  }
  if (lower.includes('迷茫') || lower.includes('confus') || lower.includes('方向') || lower.includes('uncertain') || lower.includes('lost') || lower.includes('不确定')) {
    return 'confused'
  }
  if (lower.includes('开心') || lower.includes('happy') || lower.includes('高兴') || lower.includes('进步') || lower.includes('progress') || lower.includes('满意') || lower.includes('满意') || lower.includes('good') || lower.includes('great')) {
    return 'happy'
  }
  return 'neutral'
}

function buildStudyInsights(ctx: MoodContext, locale: Locale): string {
  const today = new Date()
  const todayStr = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`

  const todayTasks = ctx.tasks.filter((t) => t.date === todayStr)
  const todayDone = todayTasks.filter((t) => t.completed).length
  const completionRate = todayTasks.length > 0 ? Math.round((todayDone / todayTasks.length) * 100) : 0

  let streak = 0
  for (let i = 0; i < 365; i++) {
    const d = new Date(today)
    d.setDate(d.getDate() - i)
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
    if (ctx.checkIns.some((r) => r.date === key && r.checked)) {
      streak++
    } else if (i > 0) {
      break
    }
  }

  if (locale === 'zh') {
    let insights = `\n\n---\n\n### 📊 学习洞察\n`
    insights += `- **今日完成率**: ${completionRate}%（${todayDone}/${todayTasks.length} 个任务）\n`
    insights += `- **连续打卡**: ${streak} 天\n`
    insights += `- **总任务数**: ${ctx.tasks.length} 个\n`
    return insights
  }

  let insights = `\n\n---\n\n### 📊 Study Insights\n`
  insights += `- **Today's completion rate**: ${completionRate}% (${todayDone}/${todayTasks.length} tasks)\n`
  insights += `- **Current streak**: ${streak} days\n`
  insights += `- **Total tasks**: ${ctx.tasks.length}\n`
  return insights
}

function getMoodResponse(_text: string, moodType: ReturnType<typeof detectMoodType>, locale: Locale, ctx: MoodContext): string {
  const studyInsights = buildStudyInsights(ctx, locale)

  if (locale === 'zh') {
    const responses: Record<string, string> = {
      anxious: `我理解你的焦虑，考研路上的不安是非常正常的感受。让我们一起来看看：

### 🌿 情绪疏导

1. **接纳焦虑** - 适度的焦虑其实能提高学习效率，关键是不让它失控
2. **聚焦当下** - 与其担心结果，不如专注眼前能做的事
3. **分解目标** - 把大目标拆成每天的小任务，逐一完成会带来成就感

### 💡 建议
- 尝试 **4-7-8 呼吸法**：吸气4秒、屏息7秒、呼气8秒
- 每学习50分钟休息10分钟，避免疲劳加剧焦虑
- 和研友交流，你会发现很多人有同样的感受${studyInsights}`,

      stressed: `听起来你承受着不小的压力。深呼吸，让我来帮你分析一下：

### 🌿 情绪疏导

1. **识别压力源** - 找出具体的压力来源，是进度不够还是期望太高？
2. **调整节奏** - 高压状态下强行加量只会适得其反
3. **给自己松绑** - 完美主义是压力的最大帮凶，"完成"比"完美"更重要

### 💡 建议
- 重新评估每日计划，确保 **可持续** 的学习强度
- 留出 **放松时间**，散步、听音乐都是很好的减压方式
- 适当降低单日目标，但保持每日打卡的节奏${studyInsights}`,

      confused: `感到迷茫是很正常的，尤其是在考研准备的漫长过程中：

### 🌿 情绪疏导

1. **回到原点** - 重新审视你选择考研的初心
2. **收集信息** - 迷茫往往来自信息不足，多了解目标院校和专业的真实情况
3. **小步前进** - 不知道大方向时，先做好眼前确定的事情

### 💡 建议
- 列出你 **最确定的3件事**，从这些开始行动
- 与导师或学长学姐交流，获取第一手经验
- 设定一个 **短期里程碑**（比如本周的小目标），用小胜利建立信心${studyInsights}`,

      happy: `太棒了！看到你状态这么好，为你感到高兴！

### 🌿 趁热打铁

1. **记录这种状态** - 回忆一下是什么让你感到开心，以后可以复现
2. **保持节奏** - 好状态时不要贪多，保持稳定的节奏比冲刺更重要
3. **分享正能量** - 你的好状态也会感染身边的同学

### 💡 建议
- 趁状态好，攻克一个 **较难的章节** 或题型
- 把今天的学习方法记录下来，形成自己的 **高效学习模板**
- 适当奖励自己，让好心情持续更久${studyInsights}`,

      neutral: `谢谢你的分享，平淡的日子也是考研路上重要的一部分。

### 🌿 情绪关注

1. **觉察变化** - 持续记录情绪，可以帮助你发现潜在的压力信号
2. **建立习惯** - 情绪平稳时是建立好习惯的最佳时机
3. **未雨绸缪** - 提前规划应对压力的策略，有备无患

### 💡 建议
- 保持当前的学习节奏，**稳定就是最好的进步**
- 定期回顾学习数据，关注效率趋势
- 为自己设定 **小的奖励机制**，增加学习的愉悦感${studyInsights}`,
    }
    return responses[moodType] ?? responses['neutral']
  }

  const responses: Record<string, string> = {
    anxious: `I understand your anxiety — it's completely normal during exam prep. Let's work through this together:

### 🌿 Emotional Support

1. **Accept your anxiety** - Moderate anxiety can actually boost performance; the key is keeping it manageable
2. **Focus on the present** - Instead of worrying about outcomes, concentrate on what you can do right now
3. **Break it down** - Large goals feel overwhelming; small daily tasks build momentum

### 💡 Suggestions
- Try the **4-7-8 breathing technique**: inhale 4s, hold 7s, exhale 8s
- Study for 50 minutes, then take a 10-minute break
- Talk to fellow students — you'll find many share the same feelings${studyInsights}`,

    stressed: `It sounds like you're under significant pressure. Take a deep breath:

### 🌿 Emotional Support

1. **Identify the source** - What specifically is causing stress? Progress? Expectations?
2. **Adjust your pace** - Pushing harder under high stress usually backfires
3. **Give yourself grace** - Perfectionism is stress's best friend; "done" beats "perfect"

### 💡 Suggestions
- Reassess your daily plan to ensure **sustainable** intensity
- Schedule **genuine breaks** — walks, music, anything that relaxes you
- Lower daily targets slightly but maintain your daily check-in streak${studyInsights}`,

    confused: `Feeling lost is very common during the long exam prep journey:

### 🌿 Emotional Support

1. **Return to your "why"** - Reconnect with your original motivation for taking this exam
2. **Gather information** - Confusion often stems from insufficient information about your target school/major
3. **Take small steps** - When the big picture is unclear, focus on what's certain right now

### 💡 Suggestions
- List the **3 things you're most certain about** and start from there
- Connect with mentors or senior students for firsthand experience
- Set a **short-term milestone** (this week's goal) to build confidence through small wins${studyInsights}`,

    happy: `That's wonderful to hear! I'm genuinely happy for you!

### 🌿 Keep the Momentum

1. **Note what works** - Remember what contributed to this positive state so you can replicate it
2. **Stay consistent** - Don't overdo it in a good state; sustainable rhythm beats sprinting
3. **Share the positivity** - Your good energy will inspire those around you

### 💡 Suggestions
- Take advantage of your good state to tackle a **challenging topic**
- Document today's study methods to build your own **efficiency playbook**
- Reward yourself appropriately to sustain the positive mood${studyInsights}`,

    neutral: `Thanks for sharing — calm days are an important part of the journey too.

### 🌿 Stay Mindful

1. **Track changes** - Consistent mood logging helps detect early stress signals
2. **Build habits** - Stable emotional periods are the best time to establish good routines
3. **Prepare ahead** - Plan coping strategies now while you have the mental bandwidth

### 💡 Suggestions
- Maintain your current rhythm — **stability is the best progress**
- Periodically review your study data for efficiency trends
- Set up a **small reward system** to increase study enjoyment${studyInsights}`,
  }
  return responses[moodType] ?? responses['neutral']
}

export async function* mockMoodAIStream(
  userMessage: string,
  locale: Locale,
  ctx: MoodContext,
): AsyncGenerator<string, void, unknown> {
  const moodType = detectMoodType(userMessage)
  const responseText = getMoodResponse(userMessage, moodType, locale, ctx)

  await new Promise((resolve) => setTimeout(resolve, 500))

  const chunkSize = 3
  for (let i = 0; i < responseText.length; i += chunkSize) {
    await new Promise((resolve) => setTimeout(resolve, 20))
    yield responseText.slice(i, i + chunkSize)
  }
}

export { detectMoodType }
