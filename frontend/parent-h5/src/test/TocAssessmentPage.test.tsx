/**
 * doing/102：toC 成长观察页测试
 * 覆盖：加载并展示等级/摘要/维度/提醒/建议/免责声明、错误态、返回导航。
 */
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor } from '@testing-library/react'

const mockGetTocAssessment = vi.fn()
const mockNavigate = vi.fn()

vi.mock('@tarojs/taro', () => ({
  useRouter: vi.fn(() => ({ params: { profileId: 'p1' } })),
  default: { navigateTo: (...a: unknown[]) => mockNavigate(...a) },
}))

vi.mock('../services/toc', () => ({
  getTocAssessment: (...a: unknown[]) => mockGetTocAssessment(...a),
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
}

describe('toC 成长观察页（doing/102）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mockGetTocAssessment.mockResolvedValue(assessment)
  })

  it('加载并展示等级、摘要、维度、提醒、建议与免责声明', async () => {
    render(<TocAssessmentPage />)
    expect(await screen.findByText('成长观察')).toBeInTheDocument()
    expect(await screen.findByText(/建议关注/)).toBeInTheDocument()
    expect(screen.getByText('小明')).toBeInTheDocument()
    expect(screen.getByText(/情绪波动稍多/)).toBeInTheDocument()
    expect(screen.getByText(/情绪状态/)).toBeInTheDocument()
    expect(screen.getByText(/喜欢聊：恐龙/)).toBeInTheDocument()
    expect(screen.getByText(/近期情绪有些小波动/)).toBeInTheDocument()
    expect(screen.getByText(/非医疗诊断/)).toBeInTheDocument()
    expect(mockGetTocAssessment).toHaveBeenCalledWith('p1')
  })

  it('加载失败显示错误', async () => {
    mockGetTocAssessment.mockRejectedValueOnce(new Error('加载失败'))
    render(<TocAssessmentPage />)
    expect(await screen.findByText('加载失败')).toBeInTheDocument()
  })

  it('返回按钮回到档案页', async () => {
    render(<TocAssessmentPage />)
    await screen.findByText(/建议关注/)
    fireEvent.click(screen.getByText('返回'))
    await waitFor(() => expect(mockNavigate).toHaveBeenCalledWith({ url: '/pages/toc-profiles/index' }))
  })
})
