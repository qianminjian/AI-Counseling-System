// doing/73 T3：ConsentPage Taro 化测试（services mock + Taro 导航 mock + userEvent 点击）
import { render, screen, waitFor, act, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, it, expect, beforeEach, vi } from 'vitest'
import ConsentPage from '../pages/consent/index'

// Mock Taro 导航
vi.mock('@tarojs/taro', () => ({
  default: { redirectTo: vi.fn(), navigateTo: vi.fn() }
}))

// Mock 服务层
vi.mock('../services/index', () => ({
  withdrawConsent: vi.fn(),
  getConsentStatus: vi.fn()
}))

// Mock auth utils（isAuthenticated 返回 true：守卫不跳转，聚焦页面行为）
vi.mock('../utils/auth', () => ({
  getUser: vi.fn(),
  isAuthenticated: vi.fn(() => true)
}))

import Taro from '@tarojs/taro'
import { withdrawConsent, getConsentStatus } from '../services/index'
import { getUser, isAuthenticated } from '../utils/auth'

const mockedTaro = vi.mocked(Taro)
const mockedIsAuth = vi.mocked(isAuthenticated)

const mockUser = {
  parentId: 'p1',
  displayName: '测试家长',
  children: [
    { userId: 'c1', nickname: '小明', gradeCode: '三年级', classCode: '1班' }
  ]
}

type MockConsentStatus = {
  status: 'active' | 'withdrawn'
  consentVersion?: string
  consentedAt?: string
  withdrawnAt?: string
}

function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>((res) => { resolve = res })
  return { promise, resolve }
}

describe('ConsentPage', () => {
  beforeEach(() => {
    vi.mocked(getUser).mockReturnValue(mockUser)
    vi.mocked(withdrawConsent).mockClear()
    vi.mocked(withdrawConsent).mockResolvedValue({ message: '已成功撤回授权' })
    vi.mocked(getConsentStatus).mockClear()
    // BUG-P-P04-01：默认返回已授权状态，保证撤回流程可见
    vi.mocked(getConsentStatus).mockResolvedValue({
      status: 'active',
      consentVersion: 'v1.0',
      consentedAt: '2026-08-01T10:00:00Z'
    })
    mockedTaro.redirectTo.mockClear()
    mockedTaro.navigateTo.mockClear()
  })

  it('渲染页面标题', () => {
    render(<ConsentPage />)
    expect(screen.getByText('数据授权管理')).toBeInTheDocument()
  })

  it('未登录时守卫重定向到登录页', () => {
    mockedIsAuth.mockReturnValueOnce(false)
    render(<ConsentPage />)
    expect(mockedTaro.redirectTo).toHaveBeenCalledWith({ url: '/' })
  })

  it('渲染授权说明', () => {
    render(<ConsentPage />)
    expect(screen.getByText('授权说明')).toBeInTheDocument()
    expect(screen.getByText(/您已授权/)).toBeInTheDocument()
  })

  it('渲染孩子选择按钮', () => {
    render(<ConsentPage />)
    expect(screen.getByText(/小明/)).toBeInTheDocument()
  })

  it('选择孩子后显示撤回按钮', async () => {
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    expect(screen.getByText(/撤回「小明」的授权/)).toBeInTheDocument()
  })

  it('点击撤回进入二次确认', async () => {
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await user.click(screen.getByText(/撤回「小明」的授权/))
    expect(screen.getByText(/确认撤回？/)).toBeInTheDocument()
    expect(screen.getByText('确认撤回')).toBeInTheDocument()
    expect(screen.getByText('取消')).toBeInTheDocument()
  })

  it('确认撤回后调用 API 并显示结果', async () => {
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await user.click(screen.getByText(/撤回「小明」的授权/))
    await user.click(screen.getByText('确认撤回'))

    await waitFor(() => {
      expect(withdrawConsent).toHaveBeenCalledWith('c1')
    })
    await waitFor(() => {
      expect(screen.getByText(/已成功撤回授权/)).toBeInTheDocument()
    })
  })

  it('撤回失败时显示错误信息', async () => {
    vi.mocked(withdrawConsent).mockRejectedValue(new Error('撤回失败，请重试'))
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await user.click(screen.getByText(/撤回「小明」的授权/))
    await user.click(screen.getByText('确认撤回'))

    await waitFor(() => {
      expect(screen.getByText('撤回失败，请重试')).toBeInTheDocument()
    })
  })

  it('取消二次确认返回选择界面', async () => {
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await user.click(screen.getByText(/撤回「小明」的授权/))
    await user.click(screen.getByText('取消'))
    // 取消后确认区域消失，撤回按钮重新显示
    expect(screen.getByText(/撤回「小明」的授权/)).toBeInTheDocument()
  })

  it('孩子无年级/班级时省略括号内文案', () => {
    vi.mocked(getUser).mockReturnValue({
      parentId: 'p1',
      displayName: '测试家长',
      children: [{ userId: 'c2', nickname: '小红' }]
    })
    render(<ConsentPage />)
    expect(screen.getByText('小红（）')).toBeInTheDocument()
  })

  it('撤回成功 data 携带 message 时透传显示（DOC-073 F1：请求器统一 success 信封）', async () => {
    vi.mocked(withdrawConsent).mockResolvedValue({ message: '兜底成功' })
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await user.click(screen.getByText(/撤回「小明」的授权/))
    await user.click(screen.getByText('确认撤回'))
    await waitFor(() => {
      expect(screen.getByText(/兜底成功/)).toBeInTheDocument()
    })
  })

  it('撤回异常为非 Error 对象时显示通用错误', async () => {
    vi.mocked(withdrawConsent).mockRejectedValue('boom')
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await user.click(screen.getByText(/撤回「小明」的授权/))
    await user.click(screen.getByText('确认撤回'))
    await waitFor(() => {
      expect(screen.getByText('操作失败')).toBeInTheDocument()
    })
  })

  it('撤回成功无 message 时显示默认文案', async () => {
    vi.mocked(withdrawConsent).mockResolvedValue({})
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await user.click(screen.getByText(/撤回「小明」的授权/))
    await user.click(screen.getByText('确认撤回'))
    await waitFor(() => {
      expect(screen.getByText(/已撤回授权/)).toBeInTheDocument()
    })
  })

  it('返回按钮跳转周报页', async () => {
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/返回/))
    expect(mockedTaro.navigateTo).toHaveBeenCalledWith({ url: '/report' })
  })

  // BUG-P-P04-01 回归：选择孩子后展示授权状态（状态/时间/版本）
  it('选择孩子后展示授权状态（已授权 + 时间 + 版本）', async () => {
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await waitFor(() => {
      expect(getConsentStatus).toHaveBeenCalledWith('c1')
    })
    expect(screen.getByText('已授权')).toBeInTheDocument()
    expect(screen.getByText('政策版本')).toBeInTheDocument()
    expect(screen.getByText('v1.0')).toBeInTheDocument()
    // 已授权状态仍展示撤回按钮
    expect(screen.getByText(/撤回「小明」的授权/)).toBeInTheDocument()
  })

  // BUG-P-P04-01 回归：已撤回状态展示终态提示，无撤回按钮
  it('已撤回状态展示终态提示且无撤回按钮', async () => {
    vi.mocked(getConsentStatus).mockResolvedValue({
      status: 'withdrawn',
      consentVersion: 'v1.0',
      consentedAt: '2026-08-01T10:00:00Z',
      withdrawnAt: '2026-08-02T09:00:00Z'
    })
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await waitFor(() => {
      expect(screen.getByText('已撤回')).toBeInTheDocument()
    })
    expect(screen.getByText(/已撤回授权：孩子账号已冻结/)).toBeInTheDocument()
    expect(screen.queryByText(/撤回「小明」的授权/)).not.toBeInTheDocument()
  })

  // BUG-P-P05-01 回归：二次确认文案含"冻结账号/删除画像"具体警示
  it('二次确认文案包含冻结账号与删除画像警示', async () => {
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    await user.click(screen.getByText(/撤回「小明」的授权/))
    expect(screen.getByText(/确认撤回？/)).toBeInTheDocument()
    expect(screen.getByText(/撤回后：孩子账号将被冻结，心理画像数据将被删除/)).toBeInTheDocument()
  })

  it('切换孩子后旧孩子的迟到授权状态不覆盖当前孩子状态', async () => {
    vi.mocked(getUser).mockReturnValue({
      ...mockUser,
      children: [
        { userId: 'c1', nickname: '小明' },
        { userId: 'c2', nickname: '小红' }
      ]
    })
    const first = deferred<MockConsentStatus>()
    vi.mocked(getConsentStatus).mockImplementation((studentUserId: string) => {
      return studentUserId === 'c1'
        ? first.promise
        : Promise.resolve({ status: 'active', consentVersion: 'v2.0', consentedAt: '2026-08-02T10:00:00Z' })
    })
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    expect(await screen.findByText('加载中...')).toBeInTheDocument()
    await user.click(screen.getByText(/小红/))
    await waitFor(() => expect(getConsentStatus).toHaveBeenCalledWith('c2'))
    expect(await screen.findByText('v2.0')).toBeInTheDocument()
    await act(async () => {
      first.resolve({ status: 'withdrawn', consentVersion: 'v1.0', consentedAt: '2026-08-01T10:00:00Z', withdrawnAt: '2026-08-02T09:00:00Z' })
      await Promise.resolve()
    })
    expect(screen.getByText('v2.0')).toBeInTheDocument()
    expect(screen.queryByText('已撤回')).not.toBeInTheDocument()
    expect(screen.queryByText('v1.0')).not.toBeInTheDocument()
    expect(screen.getByText(/撤回「小红」的授权/)).toBeInTheDocument()
  })

  it('切换孩子后旧孩子迟到完成不提前结束新孩子授权状态加载', async () => {
    vi.mocked(getUser).mockReturnValue({
      ...mockUser,
      children: [
        { userId: 'c1', nickname: '小明' },
        { userId: 'c2', nickname: '小红' }
      ]
    })
    const first = deferred<MockConsentStatus>()
    const second = deferred<MockConsentStatus>()
    vi.mocked(getConsentStatus).mockImplementation((studentUserId: string) => {
      return studentUserId === 'c1' ? first.promise : second.promise
    })
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    expect(await screen.findByText('加载中...')).toBeInTheDocument()
    await user.click(screen.getByText(/小红/))
    await waitFor(() => expect(getConsentStatus).toHaveBeenCalledWith('c2'))
    await act(async () => {
      first.resolve({ status: 'withdrawn', consentVersion: 'v1.0', consentedAt: '2026-08-01T10:00:00Z', withdrawnAt: '2026-08-02T09:00:00Z' })
      await Promise.resolve()
    })
    expect(screen.getByText('加载中...')).toBeInTheDocument()
    expect(screen.queryByText('已撤回')).not.toBeInTheDocument()
    await act(async () => {
      second.resolve({ status: 'active', consentVersion: 'v2.0', consentedAt: '2026-08-02T10:00:00Z' })
      await Promise.resolve()
    })
    expect(await screen.findByText('v2.0')).toBeInTheDocument()
    expect(screen.getByText(/撤回「小红」的授权/)).toBeInTheDocument()
  })

  it('撤回二次确认期间切换孩子：重置确认状态，不误撤回新选孩子', async () => {
    vi.mocked(getUser).mockReturnValue({
      ...mockUser,
      children: [
        { userId: 'c1', nickname: '小明' },
        { userId: 'c2', nickname: '小红' }
      ]
    })
    const user = userEvent.setup()
    render(<ConsentPage />)
    await user.click(screen.getByText(/小明/))
    expect(await screen.findByText(/撤回「小明」的授权/)).toBeInTheDocument()
    await user.click(screen.getByText(/撤回「小明」的授权/))
    expect(screen.getByText('确认撤回')).toBeInTheDocument()
    await user.click(screen.getByText(/小红/))
    expect(await screen.findByText(/撤回「小红」的授权/)).toBeInTheDocument()
    expect(screen.queryByText('确认撤回')).not.toBeInTheDocument()
    expect(withdrawConsent).not.toHaveBeenCalled()
  })

  it('TOC-UP-046 撤回在途重复点击确认只发起一次请求；撤回中不可取消且不可切换孩子', async () => {
    vi.mocked(getUser).mockReturnValue({
      parentId: 'p1',
      displayName: '测试家长',
      children: [
        { userId: 'c1', nickname: '小明', gradeCode: '三年级', classCode: '1班' },
        { userId: 'c3', nickname: '小红', gradeCode: '四年级', classCode: '2班' }
      ]
    })
    let resolveWithdraw!: (v: { message?: string }) => void
    vi.mocked(withdrawConsent).mockImplementationOnce(() => new Promise((r) => { resolveWithdraw = r }))
    render(<ConsentPage />)
    fireEvent.click(screen.getByText(/小明/))
    fireEvent.click(screen.getByText(/撤回「小明」的授权/))
    const confirmBtn = screen.getByText('确认撤回')
    fireEvent.click(confirmBtn)
    fireEvent.click(confirmBtn)
    expect(withdrawConsent).toHaveBeenCalledTimes(1)
    expect(withdrawConsent).toHaveBeenCalledWith('c1')
    // 撤回中取消按钮不应关闭确认区（确认按钮显示处理中）
    fireEvent.click(screen.getByText('取消'))
    expect(screen.getByText('处理中...')).toBeInTheDocument()
    // 撤回中切换孩子不生效（仍停留在小明的确认区，不出现小红的撤回按钮）
    fireEvent.click(screen.getByText(/小红/))
    expect(screen.getByText('处理中...')).toBeInTheDocument()
    expect(screen.queryByText(/撤回「小红」的授权/)).not.toBeInTheDocument()
    await act(async () => {
      resolveWithdraw({ message: '已成功撤回授权' })
      await Promise.resolve()
    })
    expect(await screen.findByText(/已成功撤回授权/)).toBeInTheDocument()
  })
})
