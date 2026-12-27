/**
 * doing/102：toC 成长观察页测试
 * 覆盖：加载并展示等级/摘要/维度/提醒/建议/免责声明、近 4 周趋势、本周成长周报、
 *       周报降级、错误态、返回导航。
 */
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react'
import { useRouter } from '@tarojs/taro'

const mockGetTocAssessment = vi.fn()
const mockGetTocAssessmentWeekly = vi.fn()
const mockNavigate = vi.fn()

vi.mock('@tarojs/taro', () => ({
  useRouter: vi.fn(() => ({ params: { profileId: 'p1' } })),
  default: { navigateTo: (...a: unknown[]) => mockNavigate(...a) },
}))

vi.mock('../services/toc', () => ({
  getTocAssessment: (...a: unknown[]) => mockGetTocAssessment(...a),
  getTocAssessmentWeekly: (...a: unknown[]) => mockGetTocAssessmentWeekly(...a),
}))

import TocAssessmentPage from '../pages/toc-assessment/index'

const assessment = {
  profileId: 'p1',
  nickname: '小明',
  level: 'L2',
  levelLabel: '建议关注',
  summary: '最近聊天里小明情绪波动稍多一些，建议多留专属陪伴时间。',
  dimensions: [
    { key: 'emotion', label: '情绪状态', status: '需要关注', detail: '近 7 天有些低落或紧张的表达' },
    { key: 'interests', label: '兴趣与好奇心', status: '有发现', detail: '喜欢聊：恐龙、画画' },
  ],
  alerts: [{ level: 'L2', title: '近期情绪有些小波动', message: '多一点倾听和陪伴就好。' }],
  suggestions: ['这几天多留一些专属陪伴时间'],
  disclaimer: '以上为基于陪伴聊天摘要与情绪信号统计的成长观察（非医疗诊断，不能替代专业评估）。',
  dataWindowDays: 7,
  trends: {
    rangeDays: 28,
    weekly: [
      { weekStart: '2026-11-22T00:00:00Z', weekEnd: '2026-11-29T00:00:00Z', level: 'L0', levelLabel: '平稳', riskEvents: 0, sessions: 1, studentMessages: 2, turns: 4, negativeRatio: 0 },
      { weekStart: '2026-11-29T00:00:00Z', weekEnd: '2026-12-06T00:00:00Z', level: 'L1', levelLabel: '日常波动', riskEvents: 0, sessions: 1, studentMessages: 2, turns: 5, negativeRatio: 0.2 },
      { weekStart: '2026-12-06T00:00:00Z', weekEnd: '2026-12-13T00:00:00Z', level: 'L2', levelLabel: '建议关注', riskEvents: 1, sessions: 2, studentMessages: 4, turns: 8, negativeRatio: 0.5 },
      { weekStart: '2026-12-13T00:00:00Z', weekEnd: '2026-12-20T00:00:00Z', level: 'L1', levelLabel: '日常波动', riskEvents: 0, sessions: 2, studentMessages: 3, turns: 6, negativeRatio: 0.25 },
    ],
    monthly: { days: 30, level: 'L1', levelLabel: '日常波动', riskEvents: 1, sessions: 4, studentMessages: 8, turns: 18, negativeRatio: 0.3 },
    comparison: { currentLevel: 'L1', previousLevel: 'L2', direction: 'improving', levelDelta: -1, negativeRatioDelta: -0.25, riskEventsDelta: -1 },
    observationCount: 3,
  },
}

const weeklyReport = {
  ...assessment,
  period: { start: '2026-12-13T00:00:00Z', end: '2026-12-20T00:00:00Z', days: 7 },
  highlights: ['本周共进行 2 次陪伴聊天，累计 6 轮对话', '本周未发现需要特别留意的安全信号'],
  interestEvolution: { newInterests: ['太空'], ongoingInterests: ['恐龙', '画画'] },
}

describe('toC 成长观察页（doing/102）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(useRouter).mockImplementation(() => ({ params: { profileId: 'p1' } }))
    mockGetTocAssessment.mockResolvedValue(assessment)
    mockGetTocAssessmentWeekly.mockResolvedValue(weeklyReport)
  })

  it('加载并展示等级、摘要、维度、提醒、建议与免责声明', async () => {
    render(<TocAssessmentPage />)
    expect(await screen.findByText('成长观察')).toBeInTheDocument()
    expect((await screen.findAllByText(/建议关注/)).length).toBeGreaterThan(0)
    expect(screen.getByText('小明')).toBeInTheDocument()
    expect(screen.getByText(/情绪波动稍多/)).toBeInTheDocument()
    expect(screen.getByText(/情绪状态/)).toBeInTheDocument()
    expect(screen.getByText(/喜欢聊：恐龙/)).toBeInTheDocument()
    expect(screen.getByText(/近期情绪有些小波动/)).toBeInTheDocument()
    expect(screen.getByText(/非医疗诊断/)).toBeInTheDocument()
    // TOC-UP-039 成长观察页 AI 生成内容显式标识
    expect(screen.getByText(/内容由 AI 生成/)).toBeInTheDocument()
    expect(mockGetTocAssessment).toHaveBeenCalledWith('p1')
    expect(mockGetTocAssessmentWeekly).toHaveBeenCalledWith('p1')
  })

  it('展示近 4 周变化、月报与本周成长周报', async () => {
    render(<TocAssessmentPage />)
    expect(await screen.findByText('近 4 周变化')).toBeInTheDocument()
    expect(screen.getByText('和上一周相比，整体状态有所好转')).toBeInTheDocument()
    expect(screen.getByText('12/13 - 12/20')).toBeInTheDocument()
    expect(screen.getAllByText(/陪伴 2 次 · 对话 6 轮 · 负面占比 25%/).length).toBeGreaterThan(0)
    expect(screen.getByText(/近 30 天：日常波动/)).toBeInTheDocument()
    expect(screen.getByText('已记录 3 条成长观察')).toBeInTheDocument()
    expect(screen.getByText('本周成长周报')).toBeInTheDocument()
    expect(screen.getByText(/报告周期：12\/13 - 12\/20（近 7 天）/)).toBeInTheDocument()
    expect(screen.getByText(/本周共进行 2 次陪伴聊天/)).toBeInTheDocument()
    expect(screen.getByText('持续兴趣')).toBeInTheDocument()
    expect(screen.getByText('恐龙、画画')).toBeInTheDocument()
    expect(screen.getByText('新发现兴趣')).toBeInTheDocument()
    expect(screen.getByText('太空')).toBeInTheDocument()
  })

  it('周报加载失败时降级展示基础成长观察与提示', async () => {
    mockGetTocAssessment.mockResolvedValueOnce({ ...assessment, trends: undefined })
    mockGetTocAssessmentWeekly.mockRejectedValueOnce(new Error('周报加载失败'))
    render(<TocAssessmentPage />)
    expect((await screen.findAllByText(/建议关注/)).length).toBeGreaterThan(0)
    expect(screen.queryByText('近 4 周变化')).not.toBeInTheDocument()
    expect(screen.getByText('本周周报暂时无法加载，稍后再试')).toBeInTheDocument()
  })

  it('加载失败显示错误', async () => {
    mockGetTocAssessment.mockRejectedValueOnce(new Error('加载失败'))
    render(<TocAssessmentPage />)
    expect(await screen.findByText('加载失败')).toBeInTheDocument()
  })

  it('返回按钮回到档案页', async () => {
    render(<TocAssessmentPage />)
    await screen.findAllByText(/建议关注/)
    fireEvent.click(screen.getByText('返回'))
    await waitFor(() => expect(mockNavigate).toHaveBeenCalledWith({ url: '/pages/toc-profiles/index' }))
  })

  it('切换孩子后迟到旧请求响应不覆盖新孩子数据（TOC-UP-019）', async () => {
    let resolveOld: (value: unknown) => void = () => {}
    mockGetTocAssessment
      .mockImplementationOnce(() => new Promise((resolve) => { resolveOld = resolve }))
      .mockResolvedValueOnce({
        ...assessment,
        profileId: 'p2',
        nickname: '小红',
        level: 'L0',
        levelLabel: '平稳',
        summary: '小红最近状态平稳',
      })
    const { rerender } = render(<TocAssessmentPage />)
    await waitFor(() => expect(mockGetTocAssessment).toHaveBeenCalledWith('p1'))
    vi.mocked(useRouter).mockImplementation(() => ({ params: { profileId: 'p2' } }))
    rerender(<TocAssessmentPage />)
    expect(await screen.findByText('小红')).toBeInTheDocument()
    await act(async () => {
      resolveOld(assessment)
      await Promise.resolve()
    })
    expect(screen.queryByText('小明')).not.toBeInTheDocument()
    expect(screen.getByText('小红')).toBeInTheDocument()
  })

  it('TOC-UP-029 切换到缺少 profileId 时旧请求迟到不覆盖错误态', async () => {
    let resolveOld: (value: unknown) => void = () => {}
    let resolveWeekly: (value: unknown) => void = () => {}
    mockGetTocAssessment.mockImplementationOnce(() => new Promise((resolve) => { resolveOld = resolve }))
    mockGetTocAssessmentWeekly.mockImplementationOnce(() => new Promise((resolve) => { resolveWeekly = resolve }))
    const { rerender } = render(<TocAssessmentPage />)
    await waitFor(() => expect(mockGetTocAssessment).toHaveBeenCalledWith('p1'))
    vi.mocked(useRouter).mockImplementation(() => ({ params: {} }))
    rerender(<TocAssessmentPage />)
    expect(await screen.findByText('缺少孩子档案信息')).toBeInTheDocument()
    await act(async () => {
      resolveOld(assessment)
      resolveWeekly(weeklyReport)
      await Promise.resolve()
    })
    expect(screen.getByText('缺少孩子档案信息')).toBeInTheDocument()
    expect(screen.queryByText('小明')).not.toBeInTheDocument()
  })
})
