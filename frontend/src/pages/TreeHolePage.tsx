import { useEffect, useRef } from 'react'
import { motion } from 'framer-motion'
import { gsap } from 'gsap'
import { Heart, TreePine } from 'lucide-react'
import { PageHeader } from '../components/PageHeader'
import { type Locale } from '../lib/copy'

// ── Static conversation data inspired by tree-hole.html ──

interface StaticMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  time: string
  sender: string
}

const staticMessages: StaticMessage[] = [
  {
    id: 'm1',
    role: 'assistant',
    content:
      '晚上好，旅人。烛火已燃，墨香正浓。今夜，你带来了什么沉重的心事来到这间档案馆？在这里，墙壁只会聆听，树木从不泄密。',
    time: '2:03 AM',
    sender: 'The Archivist',
  },
  {
    id: 'm2',
    role: 'user',
    content:
      '今天城市太嘈杂了。我感觉自己在失去呼吸的节奏。我只需要一个让时间流淌得像蜡油滴落一样慢的地方。',
    time: '2:11 AM',
    sender: 'You',
  },
  {
    id: 'm3',
    role: 'assistant',
    content:
      '世界常常忘记，沉默并非空洞——它是一只充盈的容器。让城市的喧嚣如同雨点打在玻璃窗上——听得见，却触碰不到此处的你。要我在留声机上寻一曲安静的旋律，来配合你的心跳吗？',
    time: '2:12 AM',
    sender: 'The Archivist',
  },
]

// ── Firefly config (reused from MoodPage palette) ──

const fireflyConfig = [
  { top: '12%', left: '8%', size: 4, delay: 0, duration: 7 },
  { top: '22%', left: '82%', size: 3, delay: 2.5, duration: 9 },
  { top: '55%', left: '15%', size: 5, delay: 4, duration: 8 },
  { top: '40%', left: '68%', size: 3, delay: 1, duration: 10 },
  { top: '70%', left: '45%', size: 4, delay: 3, duration: 7.5 },
  { top: '30%', left: '38%', size: 3, delay: 5.5, duration: 8.5 },
]

// ── Props ──

interface TreeHolePageProps {
  locale: Locale
  onLocaleChange: (locale: Locale) => void
  onLogout: () => void
}

// ── Main page ──

export function TreeHolePage({ locale, onLocaleChange, onLogout }: TreeHolePageProps) {
  const containerRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const ctx = gsap.context(() => {
      const items = gsap.utils.toArray('.treehole-animate')
      items.forEach((item, i) => {
        gsap.fromTo(
          item as gsap.TweenTarget,
          { opacity: 0, y: 30 },
          {
            opacity: 1,
            y: 0,
            duration: 0.8,
            ease: 'power3.out',
            delay: i * 0.15,
          },
        )
      })
    }, containerRef)
    return () => ctx.revert()
  }, [])

  const pageTitle = locale === 'zh' ? '树洞低语' : 'Whispers in the Tree Hole'
  const pageSubtitle =
    locale === 'zh'
      ? '一个供你无声思绪栖息的安全角落……'
      : 'A safe haven for your silent thoughts...'

  return (
    <div className="mood-treehouse min-h-screen flex flex-col" ref={containerRef}>
      {/* Ambient fireflies and warm glow */}
      <div className="fixed inset-0 pointer-events-none overflow-hidden" style={{ zIndex: 1 }}>
        <div
          className="mood-glow"
          style={{ width: 420, height: 420, top: '8%', left: '50%', transform: 'translateX(-50%)' }}
        />
        <div className="mood-glow" style={{ width: 280, height: 280, bottom: '15%', right: '10%' }} />
        {fireflyConfig.map((f, i) => (
          <span
            key={i}
            className="mood-firefly"
            style={{
              top: f.top,
              left: f.left,
              width: f.size,
              height: f.size,
              animation: `mood-firefly-drift ${f.duration}s ease-in-out ${f.delay}s infinite`,
            }}
          />
        ))}
      </div>

      {/* Page header — auto-themed via CSS var overrides */}
      <PageHeader locale={locale} onLocaleChange={onLocaleChange} onLogout={onLogout} />
      <div
        className="h-px bg-gradient-to-r from-transparent via-amber-500/20 to-transparent relative"
        style={{ zIndex: 50 }}
      />

      {/* Main content */}
      <div className="flex-1 min-h-0 overflow-y-auto custom-scrollbar relative" style={{ zIndex: 10 }}>
        <div className="max-w-3xl mx-auto px-4 lg:px-0 py-8 md:py-12 pb-36">
          {/* Welcome header */}
          <motion.div
            initial={{ opacity: 0, y: 20 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.6 }}
            className="treehole-animate text-center mb-12 space-y-2"
          >
            {/* Warm icon */}
            <div className="flex justify-center mb-6">
              <div
                className="w-16 h-16 rounded-full flex items-center justify-center"
                style={{
                  background:
                    'radial-gradient(circle, rgba(232, 168, 76, 0.2) 0%, rgba(232, 168, 76, 0.05) 70%)',
                }}
              >
                <TreePine className="size-8" style={{ color: '#e8a84c' }} />
              </div>
            </div>
            <h1
              className="text-3xl md:text-4xl tracking-tight font-semibold"
              style={{ color: '#faf0dc' }}
            >
              {pageTitle}
            </h1>
            <p className="text-sm italic" style={{ color: 'rgba(232, 213, 176, 0.5)' }}>
              {pageSubtitle}
            </p>
          </motion.div>

          {/* Message bubbles */}
          <div className="space-y-6 md:space-y-8">
            {staticMessages.map((message, idx) => (
              <motion.div
                key={message.id}
                initial={{ opacity: 0, y: 15 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.5, delay: 0.3 + idx * 0.2 }}
                className={`treehole-animate flex gap-2.5 ${
                  message.role === 'user' ? 'justify-end' : 'justify-start'
                }`}
              >
                {/* Assistant avatar */}
                {message.role === 'assistant' && (
                  <div
                    className="flex-shrink-0 w-8 h-8 rounded-full flex items-center justify-center mt-1"
                    style={{ background: 'rgba(232, 168, 76, 0.15)' }}
                  >
                    <Heart className="size-4" style={{ color: '#e8a84c' }} />
                  </div>
                )}

                {/* Bubble */}
                <div
                  className={`max-w-[85%] md:max-w-[75%] rounded-2xl px-5 py-4 ${
                    message.role === 'user'
                      ? 'mood-user-note rounded-br-md'
                      : 'mood-parchment-msg rounded-bl-md'
                  }`}
                >
                  <p
                    className={`text-sm md:text-base leading-relaxed ${
                      message.role === 'user' ? 'whitespace-pre-wrap' : ''
                    } ${message.role === 'user' ? 'italic' : ''}`}
                  >
                    {message.content}
                  </p>
                  {/* Metadata row */}
                  <div
                    className="mt-3 flex justify-between items-center"
                    style={{ fontSize: '10px', letterSpacing: '0.1em', textTransform: 'uppercase' }}
                  >
                    <span style={{ color: message.role === 'user' ? '#a89880' : '#8a7a65' }}>
                      {message.role === 'user'
                        ? locale === 'zh'
                          ? '你'
                          : 'You'
                        : locale === 'zh'
                          ? '守望者'
                          : 'The Archivist'}
                    </span>
                    <span style={{ color: message.role === 'user' ? '#a89880' : '#8a7a65' }}>
                      {message.time}
                    </span>
                  </div>
                </div>

                {/* User avatar (right side) */}
                {message.role === 'user' && (
                  <div
                    className="flex-shrink-0 w-8 h-8 rounded-full flex items-center justify-center mt-1"
                    style={{
                      background: 'rgba(212, 148, 58, 0.2)',
                      border: '1px solid rgba(212, 148, 58, 0.3)',
                    }}
                  >
                    <TreePine className="size-4" style={{ color: '#e8a84c' }} />
                  </div>
                )}
              </motion.div>
            ))}

            {/* Thinking indicator */}
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              transition={{ duration: 0.5, delay: 1.0 }}
              className="treehole-animate flex justify-start items-center gap-3"
            >
              <div
                className="w-8 h-8 rounded-full flex items-center justify-center"
                style={{ background: 'rgba(232, 168, 76, 0.15)' }}
              >
                <div className="flex items-center gap-1">
                  <span
                    className="block w-1.5 h-1.5 rounded-full"
                    style={{ background: '#e8a84c', animation: 'mood-dot-bounce 1.4s infinite ease-in-out 0s' }}
                  />
                  <span
                    className="block w-1.5 h-1.5 rounded-full"
                    style={{ background: '#e8a84c', animation: 'mood-dot-bounce 1.4s infinite ease-in-out 0.2s' }}
                  />
                  <span
                    className="block w-1.5 h-1.5 rounded-full"
                    style={{ background: '#e8a84c', animation: 'mood-dot-bounce 1.4s infinite ease-in-out 0.4s' }}
                  />
                </div>
              </div>
              <span
                className="text-xs font-bold italic"
                style={{ color: '#a89880', letterSpacing: '0.1em', textTransform: 'uppercase' }}
              >
                {locale === 'zh' ? '蘸墨中……' : 'Dipping the quill...'}
              </span>
            </motion.div>
          </div>
        </div>
      </div>

      {/* Input area (desk style) */}
      <div className="mood-desk shrink-0 p-4" style={{ zIndex: 20 }}>
        <div className="max-w-3xl mx-auto">
          <div
            className="flex items-end gap-2 p-2 rounded-2xl"
            style={{
              background: 'linear-gradient(145deg, #f5e6c8 0%, #eddcb5 100%)',
              boxShadow: '0 -4px 20px rgba(232, 168, 76, 0.08), 0 2px 10px rgba(0,0,0,0.2)',
            }}
          >
            <textarea
              placeholder={
                locale === 'zh'
                  ? '在这里写下你的秘密……'
                  : 'Write your secrets here...'
              }
              rows={1}
              className="flex-1 resize-none px-3 py-2 text-sm outline-none max-h-32 min-h-[36px] bg-transparent"
              style={{ color: '#3a2a1a', height: 'auto', overflow: 'hidden' }}
              aria-label={
                locale === 'zh'
                  ? '在这里写下你的秘密'
                  : 'Write your secrets here'
              }
              readOnly
            />
            <div
              className="flex-shrink-0 p-2.5 rounded-xl"
              style={{ background: '#c4a878', color: '#8a7a65' }}
            >
              <Heart className="size-4" />
            </div>
          </div>
        </div>
      </div>

      {/* Inline keyframes for dot bounce (scoped via style tag) */}
      <style>{`
        @keyframes mood-dot-bounce {
          0%, 80%, 100% { transform: translateY(0); }
          40% { transform: translateY(-6px); }
        }
      `}</style>
    </div>
  )
}
