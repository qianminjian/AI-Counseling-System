/**
 * doing/85 TOC-001/002：toC 家庭版页面测试
 * 覆盖：登录页（空输入校验错误提示/登录/注册按钮链路）、档案页（列表/空昵称校验/删除/退出）。
 * 模式：Taro mock + services/toc mock（DeviceConfigPage.test.tsx 同构）；
 * 输入格式校验由 utils/tocAuth 纯函数测试覆盖（tocAuth.test.ts，Taro Input jsdom 不可驱动）。
 */
import { describe, it, expect, vi, beforeEach } from 'vitest'
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react'
import { ApiError } from '../../../shared/src/auth-transport/apiError'

const mockSendCode = vi.fn(() => Promise.resolve({ phone: '138****8000', expiresInSeconds: 300, code: '123456' }))
const mockLogin = vi.fn(() => Promise.resolve({ token: 't', familyAccountId: 'f1', phone: '138****8000', displayName: '家庭' }))
const mockRegister = vi.fn(() => Promise.resolve({ token: 't', familyAccountId: 'f1', phone: '138****8000', displayName: '家庭' }))
const mockList = vi.fn(() => Promise.resolve([
  { profileId: 'p1', familyAccountId: 'f1', nickname: '小明', age: 8, interests: '恐龙,画画' },
]))
const mockCreate = vi.fn(() => Promise.resolve({ profileId: 'p2', familyAccountId: 'f1', nickname: '小红' }))
const mockUpdate = vi.fn(() => Promise.resolve({}))
const mockDelete = vi.fn(() => Promise.resolve())
const mockListDevices = vi.fn(() => Promise.resolve([
  { deviceCode: 'K7M2P9XW4AQ', deviceType: 'desk_toy', firmwareVersion: 'v0.1.0', status: 'ONLINE_BOUND', online: true },
]))
const mockUnbind = vi.fn(() => Promise.resolve({}))
const mockPrivacyOverview = vi.fn(() => Promise.resolve({
  familyAccountId: 'f1', phone: '138****8000', status: 'ACTIVE', profileCount: 2, deviceCount: 1,
  dataRetentionNote: '删除后数据不可恢复（TOC-007）',
}))
const mockDeletePrivacy = vi.fn(() => Promise.resolve({ unboundDevices: 1, deletedProfiles: 2, accountStatus: 'DISABLED' }))
const mockClearTocSession = vi.fn()
type MockPrefs = { deviceCode: string; volume?: number; voicePersona?: string; dialoguePref?: string }
type MockPrefsResponse = { deviceCode: string; volume: number; voicePersona: string; dialoguePref: string }
const mockGetPrefs = vi.fn<(...args: unknown[]) => Promise<MockPrefs>>(() => Promise.resolve({ deviceCode: 'K7M2P9XW4AQ' }))
const mockSetPrefs = vi.fn<(...args: unknown[]) => Promise<MockPrefsResponse>>(() => Promise.resolve({ deviceCode: 'K7M2P9XW4AQ', volume: 80, voicePersona: 'xiaoxing', dialoguePref: 'gentle' }))
const mockNavigate = vi.fn()
const mockReLaunch = vi.fn()

vi.mock('@tarojs/taro', () => ({
  default: { navigateTo: (...a: unknown[]) => mockNavigate(...a), reLaunch: (...a: unknown[]) => mockReLaunch(...a) },
}))

vi.mock('../services/device', () => ({
  listTocDevices: (...a: unknown[]) => mockListDevices(...a),
  tocUnbindDevice: (...a: unknown[]) => mockUnbind(...a),
  getTocPreferences: (...a: unknown[]) => mockGetPrefs(...a),
  setTocPreferences: (...a: unknown[]) => mockSetPrefs(...a),
}))

vi.mock('../services/toc', () => ({
  sendTocCode: (...a: unknown[]) => mockSendCode(...a),
  tocLogin: (...a: unknown[]) => mockLogin(...a),
  tocRegister: (...a: unknown[]) => mockRegister(...a),
  listTocProfiles: (...a: unknown[]) => mockList(...a),
  createTocProfile: (...a: unknown[]) => mockCreate(...a),
  updateTocProfile: (...a: unknown[]) => mockUpdate(...a),
  deleteTocProfile: (...a: unknown[]) => mockDelete(...a),
  getTocPrivacyOverview: (...a: unknown[]) => mockPrivacyOverview(...a),
  deleteTocPrivacyData: (...a: unknown[]) => mockDeletePrivacy(...a),
  saveTocSession: vi.fn(),
  clearTocSession: (...a: unknown[]) => mockClearTocSession(...a),
}))

import TocLoginPage from '../pages/toc-login/index'
import TocProfilesPage from '../pages/toc-profiles/index'
import TocDevicesPage from '../pages/toc-devices/index'
import TocPrivacyPage from '../pages/toc-privacy/index'

beforeEach(() => {
  // 防止某一用例失败后遗留 mockImplementationOnce 队列污染后续用例
  mockGetPrefs.mockReset()
  mockGetPrefs.mockResolvedValue({ deviceCode: 'K7M2P9XW4AQ' })
  mockSetPrefs.mockReset()
  mockSetPrefs.mockResolvedValue({ deviceCode: 'K7M2P9XW4AQ', volume: 80, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })
})

describe('toC 登录页（TOC-001）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mockSendCode.mockReset().mockResolvedValue({ phone: '138****8000', expiresInSeconds: 300, code: '123456' })
    mockLogin.mockReset().mockResolvedValue({ token: 't', familyAccountId: 'f1', phone: '138****8000', displayName: '家庭' })
    mockRegister.mockReset().mockResolvedValue({ token: 't', familyAccountId: 'f1', phone: '138****8000', displayName: '家庭' })
  })

  it('空手机号点发送：展示校验错误且不调接口', async () => {
    render(<TocLoginPage />)
    fireEvent.click(screen.getByText('获取验证码'))
    expect(await screen.findByText('请输入手机号')).toBeInTheDocument()
    expect(mockSendCode).not.toHaveBeenCalled()
  })

  it('空手机号点登录：展示校验错误且不调接口', async () => {
    render(<TocLoginPage />)
    fireEvent.click(screen.getByText('登录'))
    expect(await screen.findByText('请输入手机号')).toBeInTheDocument()
    expect(mockLogin).not.toHaveBeenCalled()
  })

  it('无验证码点注册：展示验证码校验错误', async () => {
    render(<TocLoginPage />)
    fireEvent.click(screen.getByText('注册新账号'))
    expect(await screen.findByText('请输入手机号')).toBeInTheDocument()
    expect(mockRegister).not.toHaveBeenCalled()
  })

  it('渲染核心元素：标题/手机号输入/验证码输入/登录注册按钮', () => {
    render(<TocLoginPage />)
    expect(screen.getByText('波波小伙伴')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('请输入手机号')).toBeInTheDocument()
    expect(screen.getByPlaceholderText('请输入验证码')).toBeInTheDocument()
    expect(screen.getByText('登录')).toBeInTheDocument()
    expect(screen.getByText('注册新账号')).toBeInTheDocument()
  })

  it('获取验证码请求在途时重复点击只发送一次', async () => {
    let resolveSend!: (value: { phone: string; expiresInSeconds: number; code: string }) => void
    mockSendCode.mockImplementationOnce(() => new Promise<{ phone: string; expiresInSeconds: number; code: string }>((resolve) => { resolveSend = resolve }))
    render(<TocLoginPage />)
    fireEvent.input(screen.getAllByPlaceholderText('请输入手机号')[0], { target: { value: '13800138000' } })
    const sendBtn = screen.getByText('获取验证码')
    fireEvent.click(sendBtn)
    fireEvent.click(sendBtn)
    expect(mockSendCode).toHaveBeenCalledTimes(1)
    await act(async () => {
      resolveSend({ phone: '138****8000', expiresInSeconds: 300, code: '123456' })
      await Promise.resolve()
    })
    expect(await screen.findByText(/演示环境验证码：123456/)).toBeInTheDocument()
  })

  it('登录请求在途时重复点击只发起一次登录请求', async () => {
    let resolveLogin!: (value: { token: string; refreshToken?: string; familyAccountId: string; phone: string; displayName: string }) => void
    mockLogin.mockImplementationOnce(() => new Promise<{ token: string; refreshToken?: string; familyAccountId: string; phone: string; displayName: string }>((resolve) => { resolveLogin = resolve }))
    render(<TocLoginPage />)
    fireEvent.input(screen.getAllByPlaceholderText('请输入手机号')[0], { target: { value: '13900000000' } })
    fireEvent.input(screen.getAllByPlaceholderText('请输入验证码')[0], { target: { value: '123456' } })
    const loginBtn = screen.getByText('登录')
    fireEvent.click(loginBtn)
    fireEvent.click(loginBtn)
    expect(mockLogin).toHaveBeenCalledTimes(1)
    await act(async () => {
      resolveLogin({ token: 't', refreshToken: 'r', familyAccountId: 'f1', phone: '139****0000', displayName: '家庭' })
      await Promise.resolve()
    })
    await waitFor(() => expect(mockNavigate).toHaveBeenCalledWith({ url: '/pages/toc-profiles/index' }))
    expect(mockNavigate).toHaveBeenCalledTimes(1)
  })

  it('TOC-UP-045 发送验证码在途修改手机号：旧手机号迟到响应不回显验证码也不启动倒计时', async () => {
    let resolveSend!: (value: { phone: string; expiresInSeconds: number; code: string }) => void
    mockSendCode.mockImplementationOnce(() => new Promise<{ phone: string; expiresInSeconds: number; code: string }>((resolve) => { resolveSend = resolve }))
    render(<TocLoginPage />)
    const phoneInput = screen.getByPlaceholderText('请输入手机号')
    fireEvent.input(phoneInput, { target: { value: '13800138000' } })
    fireEvent.click(screen.getByText('获取验证码'))
    fireEvent.input(phoneInput, { target: { value: '13900000000' } })
    await act(async () => {
      resolveSend({ phone: '138****8000', expiresInSeconds: 300, code: '123456' })
      await Promise.resolve()
    })
    expect(screen.queryByText(/演示环境验证码/)).not.toBeInTheDocument()
    expect(screen.queryByText('60s')).not.toBeInTheDocument()
    expect(screen.getByText('获取验证码')).toBeInTheDocument()
  })

  it('TOC-UP-045 验证码回显后修改手机号：清空旧验证码回显与倒计时，可立即为新手机号获取', async () => {
    render(<TocLoginPage />)
    const phoneInput = screen.getByPlaceholderText('请输入手机号')
    fireEvent.input(phoneInput, { target: { value: '13800138000' } })
    fireEvent.click(screen.getByText('获取验证码'))
    expect(await screen.findByText(/演示环境验证码：123456/)).toBeInTheDocument()
    expect(screen.getByText('60s')).toBeInTheDocument()
    fireEvent.input(phoneInput, { target: { value: '13900000000' } })
    expect(screen.queryByText(/演示环境验证码/)).not.toBeInTheDocument()
    expect(screen.queryByText('60s')).not.toBeInTheDocument()
    expect(screen.getByText('获取验证码')).toBeInTheDocument()
  })

  it('TOC-UP-045 页面卸载后迟到的验证码响应不再启动倒计时', async () => {
    vi.useFakeTimers()
    try {
      let resolveSend!: (value: { phone: string; expiresInSeconds: number; code: string }) => void
      mockSendCode.mockImplementationOnce(() => new Promise<{ phone: string; expiresInSeconds: number; code: string }>((resolve) => { resolveSend = resolve }))
      const { unmount } = render(<TocLoginPage />)
      fireEvent.input(screen.getByPlaceholderText('请输入手机号'), { target: { value: '13800138000' } })
      fireEvent.click(screen.getByText('获取验证码'))
      unmount()
      await act(async () => {
        resolveSend({ phone: '138****8000', expiresInSeconds: 300, code: '123456' })
        await Promise.resolve()
      })
      expect(vi.getTimerCount()).toBe(0)
    } finally {
      vi.useRealTimers()
    }
  })

  it('登录请求在途时点击注册不会并发发起注册请求', async () => {
    let resolveLogin!: (value: { token: string; refreshToken?: string; familyAccountId: string; phone: string; displayName: string }) => void
    mockLogin.mockImplementationOnce(() => new Promise<{ token: string; refreshToken?: string; familyAccountId: string; phone: string; displayName: string }>((resolve) => { resolveLogin = resolve }))
    render(<TocLoginPage />)
    fireEvent.input(screen.getAllByPlaceholderText('请输入手机号')[0], { target: { value: '13900000000' } })
    fireEvent.input(screen.getAllByPlaceholderText('请输入验证码')[0], { target: { value: '123456' } })
    fireEvent.click(screen.getByText('登录'))
    fireEvent.click(screen.getByText('注册新账号'))
    expect(mockRegister).not.toHaveBeenCalled()
    await act(async () => {
      resolveLogin({ token: 't', refreshToken: 'r', familyAccountId: 'f1', phone: '139****0000', displayName: '家庭' })
      await Promise.resolve()
    })
    await waitFor(() => expect(mockNavigate).toHaveBeenCalledWith({ url: '/pages/toc-profiles/index' }))
  })
})

describe('toC 家庭档案页（TOC-002）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('档案列表：展示昵称/年龄/兴趣', async () => {
    render(<TocProfilesPage />)
    expect(await screen.findByText('小明')).toBeInTheDocument()
    expect(screen.getByText(/8 岁/)).toBeInTheDocument()
    expect(screen.getByText(/恐龙,画画/)).toBeInTheDocument()
  })

  it('空档案列表：展示引导文案', async () => {
    mockList.mockResolvedValueOnce([])
    render(<TocProfilesPage />)
    expect(await screen.findByText('还没有孩子档案，添加第一个吧')).toBeInTheDocument()
  })

  it('空昵称点添加：展示校验错误且不调接口', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('添加档案'))
    expect(await screen.findByText('昵称必填')).toBeInTheDocument()
    expect(mockCreate).not.toHaveBeenCalled()
  })

  it('删除：调用删除并刷新列表', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('删除'))
    await waitFor(() => expect(mockDelete).toHaveBeenCalledWith('p1'))
  })

  it('创建档案成功：提交表单并刷新列表', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    // Taro Input 渲染双节点（taro-input-core + 内部 input），取首个
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '小红' } })
    fireEvent.input(screen.getAllByPlaceholderText('年龄')[0], { target: { value: '7' } })
    fireEvent.input(screen.getAllByPlaceholderText(/兴趣/)[0], { target: { value: '恐龙' } })
    fireEvent.click(screen.getByText('添加档案'))
    await waitFor(() => expect(mockCreate).toHaveBeenCalledWith(
      expect.objectContaining({ nickname: '小红', age: 7, interests: '恐龙' })))
  })

  it('创建档案：年龄越界/非整数时前端校验报错且不调接口（TOC-UP-022）', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '小红' } })
    fireEvent.input(screen.getAllByPlaceholderText('年龄')[0], { target: { value: '19' } })
    fireEvent.click(screen.getByText('添加档案'))
    expect(await screen.findByText('年龄需在 1-18 之间')).toBeInTheDocument()
    expect(mockCreate).not.toHaveBeenCalled()
    fireEvent.input(screen.getAllByPlaceholderText('年龄')[0], { target: { value: '1.5' } })
    fireEvent.click(screen.getByText('添加档案'))
    expect(await screen.findByText('年龄格式不正确')).toBeInTheDocument()
    expect(mockCreate).not.toHaveBeenCalled()
  })

  it('创建档案：昵称/兴趣超长时前端校验报错且不调接口（TOC-UP-023）', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '名'.repeat(51) } })
    fireEvent.click(screen.getByText('添加档案'))
    expect(await screen.findByText('昵称不能超过 50 个字符')).toBeInTheDocument()
    expect(mockCreate).not.toHaveBeenCalled()
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '小红' } })
    fireEvent.input(screen.getAllByPlaceholderText(/兴趣/)[0], { target: { value: '兴'.repeat(501) } })
    fireEvent.click(screen.getByText('添加档案'))
    expect(await screen.findByText('兴趣内容不能超过 500 个字符')).toBeInTheDocument()
    expect(mockCreate).not.toHaveBeenCalled()
  })

  it('编辑档案：回填表单并保存修改', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('编辑'))
    expect(screen.getByText('保存修改')).toBeInTheDocument()
    expect((screen.getAllByPlaceholderText('孩子昵称（必填）')[0] as HTMLInputElement).value).toBe('小明')
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '小明明' } })
    fireEvent.click(screen.getByText('保存修改'))
    await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith('p1', expect.objectContaining({ nickname: '小明明' })))
  })

  it('编辑档案：清空年龄/兴趣/性别时显式提交 null（TOC-UP-015）', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('编辑'))
    fireEvent.input(screen.getAllByPlaceholderText('年龄')[0], { target: { value: '' } })
    fireEvent.input(screen.getAllByPlaceholderText(/兴趣/)[0], { target: { value: '' } })
    fireEvent.click(screen.getByText('保存修改'))
    await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith('p1', {
      nickname: '小明',
      age: null,
      gender: null,
      interests: null,
    }))
  })

  it('创建档案保存中重复点击只发起一次请求（TOC-UP-016）', async () => {
    let resolveCreate: (value: unknown) => void = () => {}
    mockCreate.mockImplementationOnce(() => new Promise((resolve) => { resolveCreate = resolve }))
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '小红' } })
    const saveBtn = screen.getByText('添加档案')
    fireEvent.click(saveBtn)
    fireEvent.click(saveBtn)
    expect(mockCreate).toHaveBeenCalledTimes(1)
    await act(async () => {
      resolveCreate({ profileId: 'p2', familyAccountId: 'f1', nickname: '小红' })
      await Promise.resolve()
    })
    await waitFor(() => expect(mockCreate).toHaveBeenCalledTimes(1))
  })

  it('删除档案在途重复点击只发起一次请求，删除正在编辑的档案后退出编辑态（TOC-UP-016）', async () => {
    let resolveDelete: () => void = () => {}
    mockDelete.mockImplementationOnce(() => new Promise<void>((resolve) => { resolveDelete = resolve }))
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('编辑'))
    expect(screen.getByText('保存修改')).toBeInTheDocument()
    const delBtn = screen.getByText('删除')
    fireEvent.click(delBtn)
    fireEvent.click(delBtn)
    expect(mockDelete).toHaveBeenCalledTimes(1)
    await act(async () => {
      resolveDelete()
      await Promise.resolve()
    })
    await waitFor(() => expect(screen.queryByText('保存修改')).not.toBeInTheDocument())
  })

  it('TOC-UP-035 删除在途时切换到编辑其他档案，删除完成不误清空新编辑态', async () => {
    mockList.mockResolvedValueOnce([
      { profileId: 'p1', familyAccountId: 'f1', nickname: '小明', age: 8, interests: '恐龙,画画' },
      { profileId: 'p2', familyAccountId: 'f1', nickname: '小红', age: 6 },
    ])
    let resolveDelete: () => void = () => {}
    mockDelete.mockImplementationOnce(() => new Promise<void>((resolve) => { resolveDelete = resolve }))
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getAllByText('编辑')[0])
    fireEvent.click(screen.getAllByText('删除')[0])
    fireEvent.click(screen.getAllByText('编辑')[1])
    expect(screen.getByText('保存修改')).toBeInTheDocument()
    expect((screen.getAllByPlaceholderText('孩子昵称（必填）')[0] as HTMLInputElement).value).toBe('小红')
    await act(async () => {
      resolveDelete()
      await Promise.resolve()
    })
    await waitFor(() => expect(mockDelete).toHaveBeenCalledWith('p1'))
    expect(screen.getByText('保存修改')).toBeInTheDocument()
    expect((screen.getAllByPlaceholderText('孩子昵称（必填）')[0] as HTMLInputElement).value).toBe('小红')
  })

  it('TOC-UP-042 保存在途切换到编辑其他档案，保存完成不误清空新编辑态', async () => {
    mockList.mockResolvedValueOnce([
      { profileId: 'p1', familyAccountId: 'f1', nickname: '小明', age: 8, interests: '恐龙,画画' },
      { profileId: 'p2', familyAccountId: 'f1', nickname: '小红', age: 6 },
    ])
    let resolveUpdate: (value: unknown) => void = () => {}
    mockUpdate.mockImplementationOnce(() => new Promise((resolve) => { resolveUpdate = resolve }))
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getAllByText('编辑')[0])
    fireEvent.click(screen.getByText('保存修改'))
    fireEvent.click(screen.getAllByText('编辑')[1])
    expect(screen.getByText('保存修改')).toBeInTheDocument()
    expect((screen.getAllByPlaceholderText('孩子昵称（必填）')[0] as HTMLInputElement).value).toBe('小红')
    await act(async () => {
      resolveUpdate({})
      await Promise.resolve()
    })
    await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith('p1', expect.objectContaining({ nickname: '小明' })))
    expect(screen.getByText('保存修改')).toBeInTheDocument()
    expect((screen.getAllByPlaceholderText('孩子昵称（必填）')[0] as HTMLInputElement).value).toBe('小红')
  })

  it('TOC-UP-042 保存正在编辑的档案在途时点击其删除按钮不发起删除', async () => {
    let resolveUpdate: (value: unknown) => void = () => {}
    mockUpdate.mockImplementationOnce(() => new Promise((resolve) => { resolveUpdate = resolve }))
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('编辑'))
    fireEvent.click(screen.getByText('保存修改'))
    fireEvent.click(screen.getByText('删除'))
    expect(mockDelete).not.toHaveBeenCalled()
    await act(async () => {
      resolveUpdate({})
      await Promise.resolve()
    })
    await waitFor(() => expect(mockUpdate).toHaveBeenCalledTimes(1))
  })

  it('列表刷新：迟到的旧列表响应不覆盖较新结果（TOC-UP-016）', async () => {
    let resolveSecond: (value: unknown) => void = () => {}
    mockList
      .mockImplementationOnce(() => Promise.resolve([{ profileId: 'p1', familyAccountId: 'f1', nickname: '小明' }]))
      .mockImplementationOnce(() => new Promise((resolve) => { resolveSecond = resolve }))
      .mockImplementationOnce(() => Promise.resolve([]))
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '小红' } })
    fireEvent.click(screen.getByText('添加档案'))
    await waitFor(() => expect(mockList).toHaveBeenCalledTimes(2))
    fireEvent.click(screen.getByText('删除'))
    await waitFor(() => expect(screen.getByText('还没有孩子档案，添加第一个吧')).toBeInTheDocument())
    await act(async () => {
      resolveSecond([{ profileId: 'p1', familyAccountId: 'f1', nickname: '小明' }])
      await Promise.resolve()
    })
    expect(screen.queryByText('小明')).not.toBeInTheDocument()
  })

  it('创建档案失败：显示错误消息', async () => {
    mockCreate.mockRejectedValueOnce(new Error('创建失败'))
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '小红' } })
    fireEvent.click(screen.getByText('添加档案'))
    expect(await screen.findByText('创建失败')).toBeInTheDocument()
  })

  it('档案加载失败：显示错误消息', async () => {
    mockList.mockRejectedValueOnce(new Error('网络错误'))
    render(<TocProfilesPage />)
    expect(await screen.findByText('网络错误')).toBeInTheDocument()
  })

  it('退出：清空会话并回登录页', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('退出'))
    await waitFor(() => expect(mockReLaunch).toHaveBeenCalledWith({ url: '/pages/toc-login/index' }))
  })

  it('导航入口：我的终端设备 / 隐私控制', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('我的终端设备'))
    expect(mockNavigate).toHaveBeenCalledWith({ url: '/pages/toc-devices/index' })
    fireEvent.click(screen.getByText('隐私控制'))
    expect(mockNavigate).toHaveBeenCalledWith({ url: '/pages/toc-privacy/index' })
  })

  it('创建档案：选择性别后一并提交', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.input(screen.getAllByPlaceholderText('孩子昵称（必填）')[0], { target: { value: '小红' } })
    fireEvent.click(screen.getByText('男孩'))
    fireEvent.click(screen.getByText('添加档案'))
    await waitFor(() => expect(mockCreate).toHaveBeenCalledWith(
      expect.objectContaining({ nickname: '小红', gender: 'MALE' })))
  })

  it('成长观察入口：跳转评估页并携带 profileId', async () => {
    render(<TocProfilesPage />)
    await screen.findByText('小明')
    fireEvent.click(screen.getByText('成长观察'))
    expect(mockNavigate).toHaveBeenCalledWith({ url: '/pages/toc-assessment/index?profileId=p1' })
  })

describe('toC 家庭设备页（TOC-003）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('设备列表：展示设备码/类型/在线状态', async () => {
    render(<TocDevicesPage />)
    expect(await screen.findByText('K7M2P9XW4AQ')).toBeInTheDocument()
    expect(screen.getByText(/desk_toy/)).toBeInTheDocument()
    expect(screen.getByText(/在线/)).toBeInTheDocument()
  })

  it('空列表：展示引导文案', async () => {
    mockListDevices.mockResolvedValueOnce([])
    render(<TocDevicesPage />)
    expect(await screen.findByText('还没有绑定设备')).toBeInTheDocument()
  })

  it('解绑：调用解绑并刷新', async () => {
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('解绑'))
    await waitFor(() => expect(mockUnbind).toHaveBeenCalledWith('K7M2P9XW4AQ'))
  })

  it('解绑设备在途重复点击只发起一次请求（TOC-UP-017）', async () => {
    let resolveUnbind: () => void = () => {}
    mockUnbind.mockImplementationOnce(() => new Promise<void>((resolve) => { resolveUnbind = resolve }))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    const unbindBtn = screen.getByText('解绑')
    fireEvent.click(unbindBtn)
    fireEvent.click(unbindBtn)
    expect(mockUnbind).toHaveBeenCalledTimes(1)
    await act(async () => {
      resolveUnbind()
      await Promise.resolve()
    })
    await waitFor(() => expect(mockUnbind).toHaveBeenCalledTimes(1))
  })

  it('设备列表刷新：迟到旧响应不覆盖较新结果（TOC-UP-017）', async () => {
    let resolveSecond: (value: unknown) => void = () => {}
    const device = { deviceCode: 'K7M2P9XW4AQ', deviceType: 'desk_toy', firmwareVersion: 'v0.1.0', status: 'ONLINE_BOUND', online: true }
    mockListDevices
      .mockImplementationOnce(() => Promise.resolve([device]))
      .mockImplementationOnce(() => new Promise((resolve) => { resolveSecond = resolve }))
      .mockImplementationOnce(() => Promise.resolve([]))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('解绑'))
    await waitFor(() => expect(mockListDevices).toHaveBeenCalledTimes(2))
    fireEvent.click(screen.getByText('解绑'))
    await waitFor(() => expect(screen.getByText('还没有绑定设备')).toBeInTheDocument())
    await act(async () => {
      resolveSecond([device])
      await Promise.resolve()
    })
    expect(screen.queryByText('K7M2P9XW4AQ')).not.toBeInTheDocument()
  })

  it('解绑成功后关闭该设备偏好面板并清理偏好状态（TOC-UP-024）', async () => {
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('解绑'))
    await waitFor(() => expect(screen.queryByText('音量（0-100）：60')).not.toBeInTheDocument())
  })

  it('TOC-UP-036 解绑在途时切换打开其他设备偏好，解绑完成不误关闭新面板', async () => {
    mockListDevices
      .mockResolvedValueOnce([
        { deviceCode: 'DEV_A', deviceType: 'desk_toy', status: 'ONLINE_BOUND', online: true },
        { deviceCode: 'DEV_B', deviceType: 'desk_toy', status: 'ONLINE_BOUND', online: true },
      ])
      .mockResolvedValueOnce([
        { deviceCode: 'DEV_B', deviceType: 'desk_toy', status: 'ONLINE_BOUND', online: true },
      ])
    mockGetPrefs
      .mockResolvedValueOnce({ deviceCode: 'DEV_A', volume: 60, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })
      .mockResolvedValueOnce({ deviceCode: 'DEV_B', volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' })
    let resolveUnbind!: () => void
    mockUnbind.mockImplementationOnce(() => new Promise<void>((resolve) => { resolveUnbind = resolve }))
    render(<TocDevicesPage />)
    await screen.findByText('DEV_A')
    fireEvent.click(screen.getAllByText('偏好')[0])
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getAllByText('解绑')[0])
    fireEvent.click(screen.getAllByText('偏好')[1])
    expect(await screen.findByText('音量（0-100）：80')).toBeInTheDocument()
    await act(async () => {
      resolveUnbind()
      await Promise.resolve()
    })
    await waitFor(() => expect(mockUnbind).toHaveBeenCalledWith('DEV_A'))
    expect(screen.getByText('音量（0-100）：80')).toBeInTheDocument()
    expect(screen.queryByText('正在加载偏好…')).not.toBeInTheDocument()
  })

  it('绑定新设备：输入合法 11 位设备码后跳转绑定页', async () => {
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('绑定新设备'))
    fireEvent.input(screen.getAllByPlaceholderText('请输入 11 位设备码')[0], { target: { value: 'yp8uspr2q3f' } })
    fireEvent.click(screen.getByText('开始绑定'))
    await waitFor(() => expect(mockNavigate).toHaveBeenCalledWith({ url: '/pages/device/index?v=1&deviceCode=YP8USPR2Q3F' }))
  })

  it('绑定新设备：非法设备码（校验位不符）显示错误且不跳转', async () => {
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('绑定新设备'))
    fireEvent.input(screen.getAllByPlaceholderText('请输入 11 位设备码')[0], { target: { value: 'K7M2P9XW4AQ' } })
    fireEvent.click(screen.getByText('开始绑定'))
    expect(await screen.findByText(/设备码校验失败/)).toBeInTheDocument()
    expect(mockNavigate).not.toHaveBeenCalled()
  })

  it('解绑失败：显示错误消息', async () => {
    mockUnbind.mockRejectedValueOnce(new Error('解绑失败'))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('解绑'))
    expect(await screen.findByText('解绑失败')).toBeInTheDocument()
  })

  it('离线设备：展示离线状态', async () => {
    mockListDevices.mockResolvedValueOnce([
      { deviceCode: 'K7M2P9XW4AQ', deviceType: 'desk_toy', firmwareVersion: 'v0.1.0', status: 'ONLINE_BOUND', online: false },
    ])
    render(<TocDevicesPage />)
    expect(await screen.findByText(/离线/)).toBeInTheDocument()
  })

  it('偏好面板收起：再次点击偏好关闭', async () => {
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('偏好'))
    expect(screen.queryByText('音量（0-100）：60')).not.toBeInTheDocument()
  })

  it('偏好保存失败：显示错误消息', async () => {
    mockSetPrefs.mockRejectedValueOnce(new Error('保存失败'))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('保存偏好'))
    expect(await screen.findByText('保存失败')).toBeInTheDocument()
  })

  it('偏好：加载已保存偏好并原样保存，不被默认值覆盖', async () => {
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'K7M2P9XW4AQ', volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' })
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：80')).toBeInTheDocument()
    expect(mockGetPrefs).toHaveBeenCalledWith('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('保存偏好'))
    await waitFor(() => expect(mockSetPrefs).toHaveBeenCalledWith('K7M2P9XW4AQ',
      { volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' }))
  })

  it('偏好：接口返回无偏好（10003）时使用默认值并允许首次保存', async () => {
    mockGetPrefs.mockRejectedValueOnce(new ApiError(10003, '该设备无偏好设置'))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('保存偏好'))
    await waitFor(() => expect(mockSetPrefs).toHaveBeenCalledWith('K7M2P9XW4AQ',
      { volume: 60, voicePersona: 'xiaoxing', dialoguePref: 'gentle' }))
  })

  it('偏好：加载失败时显示错误且禁止以默认值保存（同 errorCode 10003 的非无偏好错误也不当作无偏好）', async () => {
    mockGetPrefs.mockRejectedValueOnce(new ApiError(10003, '设备不存在'))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('偏好加载失败，请稍后重试')).toBeInTheDocument()
    expect(screen.queryByText('保存偏好')).not.toBeInTheDocument()
    expect(screen.queryByText('音量（0-100）：60')).not.toBeInTheDocument()
    expect(mockSetPrefs).not.toHaveBeenCalled()
  })

  it('偏好：泛网络错误时同样禁止以默认值保存', async () => {
    mockGetPrefs.mockRejectedValueOnce(new Error('网络错误'))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('偏好加载失败，请稍后重试')).toBeInTheDocument()
    expect(screen.queryByText('保存偏好')).not.toBeInTheDocument()
    expect(screen.queryByText('音量（0-100）：60')).not.toBeInTheDocument()
    expect(mockSetPrefs).not.toHaveBeenCalled()
  })

  it('偏好：切换设备时迟到的旧请求不覆盖当前设备偏好', async () => {
    mockListDevices.mockResolvedValueOnce([
      { deviceCode: 'DEV_A', deviceType: 'desk_toy', status: 'ONLINE_BOUND', online: true },
      { deviceCode: 'DEV_B', deviceType: 'desk_toy', status: 'ONLINE_BOUND', online: true },
    ])
    let resolveA!: (prefs: MockPrefs) => void
    mockGetPrefs.mockImplementationOnce(() => new Promise<MockPrefs>((resolve) => { resolveA = resolve }))
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'DEV_B', volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' })
    render(<TocDevicesPage />)
    await screen.findByText('DEV_A')
    const prefButtons = screen.getAllByText('偏好')
    fireEvent.click(prefButtons[0])
    expect(await screen.findByText('正在加载偏好…')).toBeInTheDocument()
    fireEvent.click(prefButtons[1])
    expect(await screen.findByText('音量（0-100）：80')).toBeInTheDocument()
    await act(async () => {
      resolveA({ deviceCode: 'DEV_A', volume: 30, voicePersona: 'yueliang', dialoguePref: 'gentle' })
      await Promise.resolve()
    })
    expect(screen.getByText('音量（0-100）：80')).toBeInTheDocument()
    expect(screen.queryByText('音量（0-100）：30')).not.toBeInTheDocument()
    fireEvent.click(screen.getByText('保存偏好'))
    await waitFor(() => expect(mockSetPrefs).toHaveBeenCalledWith('DEV_B',
      { volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' }))
  })

  it('偏好：同一设备关闭重开后，首次请求迟到结果不覆盖第二次', async () => {
    let resolveFirst!: (prefs: MockPrefs) => void
    mockGetPrefs.mockImplementationOnce(() => new Promise<MockPrefs>((resolve) => { resolveFirst = resolve }))
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'K7M2P9XW4AQ', volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' })
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('正在加载偏好…')).toBeInTheDocument()
    fireEvent.click(screen.getByText('偏好'))
    expect(screen.queryByText('正在加载偏好…')).not.toBeInTheDocument()
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：80')).toBeInTheDocument()
    await act(async () => {
      resolveFirst({ deviceCode: 'K7M2P9XW4AQ', volume: 30, voicePersona: 'yueliang', dialoguePref: 'gentle' })
      await Promise.resolve()
    })
    expect(screen.getByText('音量（0-100）：80')).toBeInTheDocument()
    expect(screen.queryByText('音量（0-100）：30')).not.toBeInTheDocument()
  })

  it('偏好：同设备保存尚在途时重开，等待保存完成后再 GET 最新值', async () => {
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'K7M2P9XW4AQ', volume: 60, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'K7M2P9XW4AQ', volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' })
    let resolveSave!: (value: MockPrefsResponse) => void
    mockSetPrefs.mockImplementationOnce(() => new Promise<MockPrefsResponse>((resolve) => { resolveSave = resolve }))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('80'))
    fireEvent.click(screen.getByText('保存偏好'))
    fireEvent.click(screen.getByText('偏好'))
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('正在加载偏好…')).toBeInTheDocument()
    expect(mockGetPrefs).toHaveBeenCalledTimes(1)
    await act(async () => {
      resolveSave({ deviceCode: 'K7M2P9XW4AQ', volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' })
      await Promise.resolve()
    })
    expect(await screen.findByText('音量（0-100）：80')).toBeInTheDocument()
    expect(mockGetPrefs).toHaveBeenCalledTimes(2)
    expect(screen.queryByText(/偏好已保存/)).not.toBeInTheDocument()
  })

  it('偏好：同一设备重复点击保存只发送一次 PUT（禁止并发写入）', async () => {
    let resolveSave!: (value: MockPrefsResponse) => void
    mockSetPrefs.mockImplementationOnce(() => new Promise<MockPrefsResponse>((resolve) => { resolveSave = resolve }))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('保存偏好'))
    fireEvent.click(screen.getByText('保存偏好'))
    expect(mockSetPrefs).toHaveBeenCalledTimes(1)
    await act(async () => {
      resolveSave({ deviceCode: 'K7M2P9XW4AQ', volume: 60, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })
      await Promise.resolve()
    })
    expect(await screen.findByText(/偏好已保存/)).toBeInTheDocument()
  })

  it('偏好：保存期间锁定草稿编辑，避免旧保存成功提示误导新草稿', async () => {
    let resolveSave!: (value: MockPrefsResponse) => void
    mockSetPrefs.mockImplementationOnce(() => new Promise<MockPrefsResponse>((resolve) => { resolveSave = resolve }))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('80'))
    fireEvent.click(screen.getByText('保存偏好'))
    fireEvent.click(screen.getByText('30'))
    expect(screen.getByText('音量（0-100）：80')).toBeInTheDocument()
    expect(screen.queryByText('音量（0-100）：30')).not.toBeInTheDocument()
    await act(async () => {
      resolveSave({ deviceCode: 'K7M2P9XW4AQ', volume: 80, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })
      await Promise.resolve()
    })
    expect(await screen.findByText(/偏好已保存/)).toBeInTheDocument()
    expect(screen.getByText('音量（0-100）：80')).toBeInTheDocument()
  })

  it('偏好：切换设备后旧设备保存成功响应不覆盖新面板', async () => {
    mockListDevices.mockResolvedValueOnce([
      { deviceCode: 'DEV_A', deviceType: 'desk_toy', status: 'ONLINE_BOUND', online: true },
      { deviceCode: 'DEV_B', deviceType: 'desk_toy', status: 'ONLINE_BOUND', online: true },
    ])
    let resolveSave!: (value: MockPrefsResponse) => void
    mockSetPrefs.mockImplementationOnce(() => new Promise<MockPrefsResponse>((resolve) => { resolveSave = resolve }))
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'DEV_A', volume: 60, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'DEV_B', volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' })
    render(<TocDevicesPage />)
    await screen.findByText('DEV_A')
    const prefButtons = screen.getAllByText('偏好')
    fireEvent.click(prefButtons[0])
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('保存偏好'))
    fireEvent.click(prefButtons[1])
    expect(await screen.findByText('音量（0-100）：80')).toBeInTheDocument()
    await act(async () => {
      resolveSave({ deviceCode: 'DEV_A', volume: 60, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })
      await Promise.resolve()
    })
    expect(screen.getByText('音量（0-100）：80')).toBeInTheDocument()
    expect(screen.queryByText(/偏好已保存/)).not.toBeInTheDocument()
  })

  it('偏好：关闭重开后旧设备保存失败响应不覆盖新面板', async () => {
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'K7M2P9XW4AQ', volume: 80, voicePersona: 'bobo', dialoguePref: 'energetic' })
    mockGetPrefs.mockResolvedValueOnce({ deviceCode: 'K7M2P9XW4AQ', volume: 60, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })
    let rejectSave!: (reason?: unknown) => void
    mockSetPrefs.mockImplementationOnce(() => new Promise<MockPrefsResponse>((_resolve, reject) => { rejectSave = reject }))
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：80')).toBeInTheDocument()
    fireEvent.click(screen.getByText('保存偏好'))
    fireEvent.click(screen.getByText('偏好'))
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('正在加载偏好…')).toBeInTheDocument()
    expect(mockGetPrefs).toHaveBeenCalledTimes(1)
    await act(async () => {
      rejectSave(new Error('保存失败'))
      await Promise.resolve()
    })
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    expect(mockGetPrefs).toHaveBeenCalledTimes(2)
    expect(screen.queryByText('保存失败')).not.toBeInTheDocument()
    expect(screen.queryByText(/偏好已保存/)).not.toBeInTheDocument()
  })
})


  it('偏好：展开偏好面板并保存（TOC-006）', async () => {
    render(<TocDevicesPage />)
    await screen.findByText('K7M2P9XW4AQ')
    fireEvent.click(screen.getByText('偏好'))
    expect(await screen.findByText('音量（0-100）：60')).toBeInTheDocument()
    fireEvent.click(screen.getByText('80'))
    fireEvent.click(screen.getByText('保存偏好'))
    await waitFor(() => expect(mockSetPrefs).toHaveBeenCalledWith('K7M2P9XW4AQ',
      expect.objectContaining({ volume: 80, voicePersona: 'xiaoxing', dialoguePref: 'gentle' })))
    expect(await screen.findByText(/偏好已保存/)).toBeInTheDocument()
  })

describe('toC 隐私控制页（TOC-007）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mockReLaunch.mockReset()
    mockClearTocSession.mockReset()
  })

  it('数据清单：展示账号/档案数/设备数', async () => {
    render(<TocPrivacyPage />)
    expect(await screen.findByText(/138\*\*\*\*8000/)).toBeInTheDocument()
    expect(screen.getByText(/孩子档案：2 个/)).toBeInTheDocument()
    expect(screen.getByText(/绑定设备：1 台/)).toBeInTheDocument()
  })

  it('删除：先二次确认再调删除接口', async () => {
    render(<TocPrivacyPage />)
    await screen.findByText(/孩子档案：2 个/)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    fireEvent.click(screen.getByText('确认删除'))
    await waitFor(() => expect(mockDeletePrivacy).toHaveBeenCalled())
  })

  it('取消：不调删除接口', async () => {
    render(<TocPrivacyPage />)
    await screen.findByText(/孩子档案：2 个/)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    fireEvent.click(screen.getByText('取消'))
    expect(mockDeletePrivacy).not.toHaveBeenCalled()
  })

  it('删除成功：显示不可恢复提示并清空清单', async () => {
    render(<TocPrivacyPage />)
    await screen.findByText(/孩子档案：2 个/)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    fireEvent.click(screen.getByText('确认删除'))
    expect(await screen.findByText(/数据已删除且不可恢复/)).toBeInTheDocument()
  })

  it('删除成功：清空本地会话并跳转登录页（TOC-007 设计行为）', async () => {
    render(<TocPrivacyPage />)
    await screen.findByText(/孩子档案：2 个/)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    fireEvent.click(screen.getByText('确认删除'))
    await waitFor(() => expect(mockClearTocSession).toHaveBeenCalled())
    await waitFor(() => expect(mockReLaunch).toHaveBeenCalledWith({ url: '/pages/toc-login/index' }))
  })

  it('删除成功但跳转失败：不误报删除失败、隐藏删除入口并支持重试登录跳转', async () => {
    mockReLaunch.mockRejectedValueOnce(new Error('导航失败'))
    render(<TocPrivacyPage />)
    await screen.findByText(/孩子档案：2 个/)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    fireEvent.click(screen.getByText('确认删除'))
    expect(await screen.findByText(/数据已删除且不可恢复/)).toBeInTheDocument()
    expect(await screen.findByText(/页面跳转失败/)).toBeInTheDocument()
    expect(screen.queryByText('删除失败')).not.toBeInTheDocument()
    expect(screen.queryByText('删除全部数据')).not.toBeInTheDocument()
    expect(mockDeletePrivacy).toHaveBeenCalledTimes(1)
    expect(mockClearTocSession).toHaveBeenCalled()
    fireEvent.click(screen.getByText('前往登录页'))
    await waitFor(() => expect(mockReLaunch).toHaveBeenCalledTimes(2))
    expect(mockDeletePrivacy).toHaveBeenCalledTimes(1)
    expect(screen.queryByText(/页面跳转失败/)).not.toBeInTheDocument()
  })

  it('删除成功但 clearTocSession 抛异常（适配器异常路径）：不误报删除失败、不自动跳转并可重试', async () => {
    // 仅覆盖 clearTocSession 同步抛出异常的适配器路径；H5 sessionStorageImpl.remove 静默吞错无法可靠检测
    mockClearTocSession.mockImplementationOnce(() => { throw new Error('storage error') })
    render(<TocPrivacyPage />)
    await screen.findByText(/孩子档案：2 个/)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    fireEvent.click(screen.getByText('确认删除'))
    expect(await screen.findByText(/数据已删除且不可恢复/)).toBeInTheDocument()
    expect(await screen.findByText(/本地登录状态清理失败/)).toBeInTheDocument()
    expect(screen.queryByText('删除失败')).not.toBeInTheDocument()
    expect(screen.queryByText('删除全部数据')).not.toBeInTheDocument()
    expect(mockDeletePrivacy).toHaveBeenCalledTimes(1)
    expect(mockReLaunch).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText('重试清理并前往登录页'))
    await waitFor(() => expect(mockClearTocSession).toHaveBeenCalledTimes(2))
    await waitFor(() => expect(mockReLaunch).toHaveBeenCalledWith({ url: '/pages/toc-login/index' }))
    expect(mockDeletePrivacy).toHaveBeenCalledTimes(1)
    expect(screen.queryByText(/本地登录状态清理失败/)).not.toBeInTheDocument()
  })

  it('删除失败：显示错误消息且不清会话、不跳登录、不误报成功', async () => {
    mockDeletePrivacy.mockRejectedValueOnce(new Error('删除失败'))
    render(<TocPrivacyPage />)
    await screen.findByText(/孩子档案：2 个/)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    fireEvent.click(screen.getByText('确认删除'))
    expect(await screen.findByText('删除失败')).toBeInTheDocument()
    expect(screen.queryByText(/数据已删除且不可恢复/)).not.toBeInTheDocument()
    expect(mockClearTocSession).not.toHaveBeenCalled()
    expect(mockReLaunch).not.toHaveBeenCalled()
  })

  it('数据加载失败：显示错误消息', async () => {
    mockPrivacyOverview.mockRejectedValueOnce(new Error('加载失败'))
    render(<TocPrivacyPage />)
    expect(await screen.findByText('加载失败')).toBeInTheDocument()
  })

  it('删除在途：重复点击确认只发起一次请求，删除中不可取消（TOC-UP-018）', async () => {
    let resolveDelete: (value: unknown) => void = () => {}
    mockDeletePrivacy.mockImplementationOnce(() => new Promise((resolve) => { resolveDelete = resolve }))
    render(<TocPrivacyPage />)
    await screen.findByText(/孩子档案：2 个/)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    const confirmBtn = screen.getByText('确认删除')
    fireEvent.click(confirmBtn)
    fireEvent.click(confirmBtn)
    expect(mockDeletePrivacy).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByText('取消'))
    expect(screen.getByText('确认删除？此操作不可恢复')).toBeInTheDocument()
    await act(async () => {
      resolveDelete({ unboundDevices: 1, deletedProfiles: 2, accountStatus: 'DISABLED' })
      await Promise.resolve()
    })
    expect(await screen.findByText(/数据已删除且不可恢复/)).toBeInTheDocument()
    expect(mockDeletePrivacy).toHaveBeenCalledTimes(1)
  })

  it('TOC-UP-030 删除成功后迟到的数据清单响应不再回填', async () => {
    let resolveOverview: (value: unknown) => void = () => {}
    mockPrivacyOverview.mockImplementationOnce(() => new Promise((resolve) => { resolveOverview = resolve }))
    render(<TocPrivacyPage />)
    fireEvent.click(screen.getAllByText('删除全部数据')[1])
    fireEvent.click(screen.getByText('确认删除'))
    expect(await screen.findByText(/数据已删除且不可恢复/)).toBeInTheDocument()
    await act(async () => {
      resolveOverview({
        familyAccountId: 'f1', phone: '138****8000', status: 'ACTIVE', profileCount: 2, deviceCount: 1,
        dataRetentionNote: '删除后数据不可恢复（TOC-007）',
      })
      await Promise.resolve()
    })
    expect(screen.queryByText(/138\*\*\*\*8000/)).not.toBeInTheDocument()
    expect(screen.queryByText(/孩子档案：2 个/)).not.toBeInTheDocument()
  })
})
})
