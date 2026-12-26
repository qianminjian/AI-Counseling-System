/**
 * doing/85 TOC-001/002：toC 家庭账号与孩子档案 API 服务层
 * 复用 parent-h5 平台请求工厂（Bearer 注入 / 401 刷新重放）。
 * 注册/登录为匿名端点（验证码回显，演示环境）；档案 CRUD 需 toC token。
 */
import { tocRequest, tocTokens } from './request'
import { apiPath } from './endpoints'
import { sessionStorageImpl } from '../platform/storage' // familyAccountId 为 toC 特有键，不经通用 TokenStorage 接口

/** 登录/注册成功后持久化 toC token（经 TokenStorage 接口落盘，与 request 工厂共享 tocTokens 单例） */
export function saveTocSession(session: TocSession): void {
  tocTokens.setToken(session.token)
  if (session.refreshToken) {
    tocTokens.setRefreshToken(session.refreshToken)
  }
  sessionStorageImpl.set('toc_family_account_id', session.familyAccountId)
}

/** 退出登录清空 toC 会话 */
export function clearTocSession(): void {
  tocTokens.clear()
  sessionStorageImpl.remove('toc_family_account_id')
}

// ========== toC 账号 API（TOC-001） ==========

export interface TocSession {
  token: string
  refreshToken?: string
  familyAccountId: string
  phone: string
  displayName: string
}

export interface TocSendCodeResult {
  phone: string
  expiresInSeconds: number
  /**
   * 演示环境回显验证码（生产接入短信通道后移除）。
   * @deprecated 试点期演示行为（裁决 8：门禁登记 + 标注，不改短信通道）：接入短信通道
   *   （.env 设 SMS_PROVIDER=aliyun）即移除回显，届时删除本字段并同步改造
   *   tocFlow.e2e.test.ts 依赖回显的用例（新增 mock 短信通道断言）。
   * TODO[GATE-TOC-001] 上线门禁锚点：登记见 design/TASK-TRACKER.md TOC-GATE-001；
   *   移除条件 = SMS_PROVIDER=aliyun 接入短信通道。
   */
  code?: string
}

export function sendTocCode(phone: string) {
  return tocRequest<TocSendCodeResult>(apiPath('tocSendCode'), { method: 'POST', data: { phone } })
}

/** 注册成功后 token 需手动落盘（注册/登录响应含 token，request 工厂不自动写） */
export function tocRegister(phone: string, code: string) {
  return tocRequest<TocSession>(apiPath('tocRegister'), { method: 'POST', data: { phone, code } })
}

export function tocLogin(phone: string, code: string) {
  return tocRequest<TocSession>(apiPath('tocLogin'), { method: 'POST', data: { phone, code } })
}

// ========== 孩子档案 API（TOC-002） ==========

export interface TocChildProfile {
  profileId: string
  familyAccountId: string
  nickname: string
  age?: number
  gender?: string
  interests?: string
  createdAt?: string
}

/** 创建/更新档案请求体：可选字段显式 null 表示清空（TOC-UP-015） */
export interface TocProfileUpsertBody {
  nickname: string
  age?: number | null
  gender?: string | null
  interests?: string | null
}

export function listTocProfiles() {
  return tocRequest<TocChildProfile[]>(apiPath('tocProfiles'), { method: 'GET' })
}

export function createTocProfile(body: TocProfileUpsertBody) {
  return tocRequest<TocChildProfile>(apiPath('createTocProfile'), { method: 'POST', data: body })
}

export function updateTocProfile(profileId: string, body: TocProfileUpsertBody) {
  return tocRequest<TocChildProfile>(apiPath('updateTocProfile', { profileId }), { method: 'PUT', data: body })
}

export function deleteTocProfile(profileId: string) {
  return tocRequest<void>(apiPath('deleteTocProfile', { profileId }), { method: 'DELETE' })
}

// ========== 家庭设备 API（TOC-003，联动 doing/84 CFG-010） ==========

// ========== 隐私控制 API（TOC-007） ==========

export interface TocPrivacyOverview {
  familyAccountId: string
  phone: string
  status: string
  profileCount: number
  deviceCount: number
  dataRetentionNote: string
}

/** 数据清单预览 */
export function getTocPrivacyOverview() {
  return tocRequest<TocPrivacyOverview>(apiPath('tocPrivacy'), { method: 'GET' })
}

/** 删除全部家庭数据（不可逆，X-Confirm 二次确认） */
export function deleteTocPrivacyData() {
  return tocRequest<Record<string, unknown>>(apiPath('deleteTocPrivacyData'), {
    method: 'DELETE',
    headers: { 'X-Confirm': 'CONFIRM' },
  })
}

// ========== 成长观察（doing/102：陪伴聊天评估结果，非医疗诊断，仅摘要级） ==========

export interface TocAssessmentDimension {
  key: string
  label: string
  status: string
  detail: string
}

export interface TocAssessmentAlert {
  level: string
  title: string
  message: string
  createdAt?: string
}

export interface TocAssessmentWeeklyBucket {
  weekStart: string
  weekEnd: string
  level: string
  levelLabel: string
  riskEvents: number
  sessions: number
  studentMessages: number
  turns: number
  negativeRatio: number
  maxRiskSnapshot?: number
}

export interface TocAssessmentMonthly {
  days: number
  level: string
  levelLabel: string
  riskEvents: number
  sessions: number
  studentMessages: number
  turns: number
  negativeRatio: number
  maxRiskSnapshot?: number
}

export interface TocAssessmentComparison {
  currentLevel: string
  previousLevel: string
  direction: 'improving' | 'worsening' | 'stable' | 'insufficient_data' | string
  levelDelta: number
  negativeRatioDelta: number
  riskEventsDelta: number
}

export interface TocAssessmentTrends {
  rangeDays: number
  weekly: TocAssessmentWeeklyBucket[]
  monthly: TocAssessmentMonthly
  comparison: TocAssessmentComparison
  observationCount: number
}

export interface TocAssessment {
  profileId: string
  nickname: string
  level: string
  levelLabel: string
  summary: string
  dimensions: TocAssessmentDimension[]
  alerts: TocAssessmentAlert[]
  suggestions: string[]
  disclaimer: string
  dataWindowDays: number
  generatedAt?: string
  /** doing/102 Phase B：4 周趋势 + 30 天月报 + 周对比（全为计数/等级，无原文） */
  trends?: TocAssessmentTrends
}

export interface TocAssessmentInterestEvolution {
  newInterests: string[]
  ongoingInterests: string[]
}

export interface TocAssessmentWeeklyReport extends TocAssessment {
  period: { start: string; end: string; days: number }
  highlights: string[]
  interestEvolution: TocAssessmentInterestEvolution
}

/** 查询孩子「成长观察」（仅本人家庭档案，摘要级，无原始对话） */
export function getTocAssessment(profileId: string) {
  return tocRequest<TocAssessment>(apiPath('tocAssessment', { profileId }))
}

/** 查询孩子完整「成长周报」（近 7 天周期 + 要点 + 兴趣演变，非医疗诊断） */
export function getTocAssessmentWeekly(profileId: string) {
  return tocRequest<TocAssessmentWeeklyReport>(apiPath('tocAssessmentWeekly', { profileId }))
}
