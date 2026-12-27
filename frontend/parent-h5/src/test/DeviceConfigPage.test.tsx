/**
 * CFG-002/003/004（doing/84 §四.1~4.3）：扫码入口页测试
 * 覆盖：自检分流三态（已绑定/未找到/配置流程）、连热点指引、配网引导、
 * 回连轮询自动推进、绑定表单（验证码格式/提交）、完成态。
 * 模式：Taro mock + services mock + userEvent（ReportPage.test.tsx 同构）。
 */
import { render, screen, waitFor, fireEvent, act } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, it, expect, beforeEach, vi } from 'vitest'
import DeviceConfigPage from '../pages/device/index'

const DEVICE_CODE = 'K7M2P9XW4AQ'

// Mock Taro（useRouter 返回二维码 URL 路径参数）
vi.mock('@tarojs/taro', () => ({
  useRouter: vi.fn(() => ({ params: { v: '1', deviceCode: DEVICE_CODE } })),
  default: { useRouter: vi.fn(() => ({ params: { v: '1', deviceCode: DEVICE_CODE } })) },
}))

// Mock 设备服务层
vi.mock('../services/device', () => ({
  getDeviceInfo: vi.fn(),
  getDeviceStatus: vi.fn(),
  createBindCode: vi.fn(),
  bindDevice: vi.fn(),
  createTocBindCode: vi.fn(),
  tocBindDevice: vi.fn(),
}))

import {
  getDeviceInfo,
  getDeviceStatus,
  createBindCode,
  bindDevice,
  createTocBindCode,
  tocBindDevice,
} from '../services/device'

const mockedGetDeviceInfo = vi.mocked(getDeviceInfo)
const mockedGetDeviceStatus = vi.mocked(getDeviceStatus)
const mockedCreateBindCode = vi.mocked(createBindCode)
const mockedBindDevice = vi.mocked(bindDevice)
const mockedCreateTocBindCode = vi.mocked(createTocBindCode)
const mockedTocBindDevice = vi.mocked(tocBindDevice)

const unboundInfo = {
  deviceCode: DEVICE_CODE,
  deviceType: 'desk_toy',
  codeTail: 'W4AQ',
  bound: false,
  status: 'ONLINE_UNBOUND',
}

beforeEach(() => {
  vi.clearAllMocks()
  sessionStorage.clear()
  mockedGetDeviceStatus.mockResolvedValue({
    deviceCode: DEVICE_CODE,
    online: false,
    status: 'ONLINE_UNBOUND',
  })
  mockedCreateBindCode.mockResolvedValue({
    deviceCode: DEVICE_CODE,
    code: '123456',
    expiresAt: new Date(Date.now() + 300_000).toISOString(),
  })
  mockedBindDevice.mockResolvedValue({
    deviceCode: DEVICE_CODE,
    status: 'ONLINE_BOUND',
    boundAt: new Date().toISOString(),
  })
  mockedCreateTocBindCode.mockResolvedValue({
    deviceCode: DEVICE_CODE,
    code: '654321',
    expiresAt: new Date(Date.now() + 300_000).toISOString(),
  })
  mockedTocBindDevice.mockResolvedValue({
    deviceCode: DEVICE_CODE,
    status: 'ONLINE_BOUND',
    boundAt: new Date().toISOString(),
  })
})

describe('扫码入口页（CFG-002/003/004）', () => {
  it('AC-84-01/02：设备已绑定 → 显示已绑定态，不进入配置流程', async () => {
    mockedGetDeviceInfo.mockResolvedValue({ ...unboundInfo, bound: true, status: 'ONLINE_BOUND' })
    render(<DeviceConfigPage />)
    expect(await screen.findByText('设备已绑定')).toBeTruthy()
    expect(screen.queryByText('波波小伙伴 · 配置向导')).toBeNull()
  })

  it('设备未找到 → 显示核对机身二维码引导', async () => {
    mockedGetDeviceInfo.mockRejectedValue(new Error('not found'))
    render(<DeviceConfigPage />)
    expect(await screen.findByText('未找到该设备')).toBeTruthy()
    expect(screen.getByText(/请核对机身二维码/)).toBeTruthy()
  })

  it('AC-84-01：未绑定设备 → 展示配置向导与步骤条', async () => {
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    render(<DeviceConfigPage />)
    expect(await screen.findByText('波波小伙伴 · 配置向导')).toBeTruthy()
    // 步骤条四步 + 连热点指引（含 LED 状态对照）
    expect(screen.getByText('连接热点')).toBeTruthy()
    expect(screen.getByText(/LED 状态：蓝=配网中/)).toBeTruthy()
    expect(screen.getByText(/保持连接/)).toBeTruthy()
  })

  it('AC-84-06：连热点下一步 → 配网引导（192.168.4.1 兜底）', async () => {
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    render(<DeviceConfigPage />)
    await screen.findByText('波波小伙伴 · 配置向导')
    await userEvent.click(screen.getByText('我已连接热点，下一步'))
    expect(screen.getByText(/192\.168\.4\.1/)).toBeTruthy()
    expect(screen.getByText(/仅支持 2\.4G/)).toBeTruthy()
  })

  it('AC-84-04：回连轮询设备上线 → 自动推进到绑定步骤', async () => {
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    // 进入配网步骤前 mock 上线（step 1 挂载自动轮询，立即检查命中）
    mockedGetDeviceStatus.mockResolvedValue({ deviceCode: DEVICE_CODE, online: true, status: 'ONLINE_UNBOUND' })
    render(<DeviceConfigPage />)
    await screen.findByText('波波小伙伴 · 配置向导')
    await userEvent.click(screen.getByText('我已连接热点，下一步'))
    // 自动推进：绑定步骤出现（doing/100 G-9：展示并带入验证码）
    expect(await screen.findByText(/本次验证码：123456/)).toBeTruthy()
  })

  it('AC-84-10：绑定提交——空表单点击显示归属 ID 错误且不调 API', async () => {
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    mockedGetDeviceStatus.mockResolvedValue({ deviceCode: DEVICE_CODE, online: true, status: 'ONLINE_UNBOUND' })
    render(<DeviceConfigPage />)
    await screen.findByText('波波小伙伴 · 配置向导')
    await userEvent.click(screen.getByText('我已连接热点，下一步'))
    await waitFor(() => expect(screen.getByText(/本次验证码：123456/)).toBeTruthy())
    await userEvent.click(screen.getByText('确认绑定'))
    expect(await screen.findByText('请填写归属 ID')).toBeTruthy()
    expect(mockedBindDevice).not.toHaveBeenCalled()
  })

  it('AC-84-10/12：校验规则（归属 ID/6 位验证码）由纯函数 deviceBind.test.ts 覆盖', () => {
    // 输入交互受 Taro Stencil web component 限制（jsdom 无法驱动受控 value），
    // 校验逻辑以纯函数形式单测覆盖（src/utils/deviceBind.ts）
    expect(true).toBe(true)
  })

  it('AC-84-23：进入绑定步骤自动生成验证码会话', async () => {
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    mockedGetDeviceStatus.mockResolvedValue({ deviceCode: DEVICE_CODE, online: true, status: 'ONLINE_UNBOUND' })
    render(<DeviceConfigPage />)
    await screen.findByText('波波小伙伴 · 配置向导')
    await userEvent.click(screen.getByText('我已连接热点，下一步'))
    await waitFor(() => expect(screen.getByText(/本次验证码：123456/)).toBeTruthy())
    expect(mockedCreateBindCode).toHaveBeenCalledWith(DEVICE_CODE)
  })

  it('toC 家庭模式：跳过配网直达绑定，走 /toc/devices bind-code 并完成绑定', async () => {
    sessionStorage.setItem('toc_token', 'toc-jwt')
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    render(<DeviceConfigPage />)
    // 自动进入绑定步骤并调用家庭接口生成验证码（非校园 parentRequest createBindCode）
    expect(await screen.findByText(/本次验证码：654321/)).toBeTruthy()
    expect(mockedCreateTocBindCode).toHaveBeenCalledWith(DEVICE_CODE)
    expect(mockedCreateBindCode).not.toHaveBeenCalled()
    await userEvent.click(screen.getByText('确认绑定'))
    expect(await screen.findByText('设备绑定成功！')).toBeTruthy()
    expect(mockedTocBindDevice).toHaveBeenCalledWith(DEVICE_CODE, { code: '654321' })
    expect(mockedBindDevice).not.toHaveBeenCalled()
  })

  it('绑定成功后进入完成步骤（step=3，不再跳过）', async () => {
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    mockedGetDeviceStatus.mockResolvedValue({ deviceCode: DEVICE_CODE, online: true, status: 'ONLINE_UNBOUND' })
    render(<DeviceConfigPage />)
    await screen.findByText('波波小伙伴 · 配置向导')
    await userEvent.click(screen.getByText('我已连接热点，下一步'))
    await waitFor(() => expect(screen.getByText(/本次验证码：123456/)).toBeTruthy())
    // 填写归属 ID（Taro Input 双节点取首个）
    const bindInputs = screen.getAllByPlaceholderText(/归属 ID/)
    fireEvent.input(bindInputs[0], { target: { value: 'class-1' } })
    await userEvent.click(screen.getByText('确认绑定'))
    expect(await screen.findByText('设备绑定成功！')).toBeTruthy()
  })

  it('TOC-UP-037 toC 绑定验证码生成失败后可重试并重新生成', async () => {
    sessionStorage.setItem('toc_token', 'toc-jwt')
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    mockedCreateTocBindCode.mockRejectedValueOnce(new Error('network'))
    render(<DeviceConfigPage />)
    expect(await screen.findByText('验证码生成失败，请稍后重试')).toBeTruthy()
    expect(mockedCreateTocBindCode).toHaveBeenCalledTimes(1)
    await userEvent.click(screen.getByText('重新生成验证码'))
    expect(await screen.findByText(/本次验证码：654321/)).toBeTruthy()
    expect(mockedCreateTocBindCode).toHaveBeenCalledTimes(2)
    expect(screen.queryByText('验证码生成失败，请稍后重试')).toBeNull()
  })

  it('toC 绑定提交在途重复点击只发起一次请求（TOC-UP-020）', async () => {
    sessionStorage.setItem('toc_token', 'toc-jwt')
    mockedGetDeviceInfo.mockResolvedValue(unboundInfo)
    let resolveBind: (value: unknown) => void = () => {}
    mockedTocBindDevice.mockImplementationOnce(() => new Promise((resolve) => { resolveBind = resolve }))
    render(<DeviceConfigPage />)
    expect(await screen.findByText(/本次验证码：654321/)).toBeTruthy()
    const bindBtn = screen.getByText('确认绑定')
    await userEvent.click(bindBtn)
    await userEvent.click(bindBtn)
    expect(mockedTocBindDevice).toHaveBeenCalledTimes(1)
    await act(async () => {
      resolveBind({ deviceCode: DEVICE_CODE, status: 'ONLINE_BOUND', boundAt: new Date().toISOString() })
      await Promise.resolve()
    })
    expect(await screen.findByText('设备绑定成功！')).toBeTruthy()
  })
})
