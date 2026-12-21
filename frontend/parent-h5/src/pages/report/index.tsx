import { useState, useEffect, useRef } from 'react'
import { View, Text, Button } from '@tarojs/components'
import { getReport } from '../../services/index'
import type { ReportData } from '../../services/index'
import { getUser, clearAuth, isAuthenticated } from '../../utils/auth'
import type { ChildInfo } from '../../utils/auth'
import { redirectTo, navigateTo } from '../../utils/nav'
import { emotionLabel as toZhLabel, emotionEmoji as toEmoji } from '../../../../shared/src/emotionMeta'

/** OBS-P-03-01（2026-08-12）：ISO 起始日 → "M月D日 - M月D日" 周报统计范围 */
function formatWeekRange(weekStartIso: string): string {
  const start = new Date(weekStartIso)
  if (Number.isNaN(start.getTime())) return ''
  const end = new Date()
  const fmt = (d: Date) => `${d.getMonth() + 1}月${d.getDate()}日`
  return `${fmt(start)} - ${fmt(end)}`
}

export default function ReportPage() {
  const user = getUser()
  const children = user?.children || []
  const [report, setReport] = useState<ReportData | null>(null)
  // BUG-P-P06-01 回归（TOC-UP-012）：无绑定孩子时不能停在永久 loading，空态需立即可见
  const [loading, setLoading] = useState(children.length > 0)
  const [error, setError] = useState('')
  const [selectedChild, setSelectedChild] = useState<ChildInfo | null>(null)
  const requestSeqRef = useRef(0)

  // 登录守卫：未登录跳回登录页（隐私数据页保护）
  useEffect(() => {
    if (!isAuthenticated()) {
      redirectTo('/')
    }
  }, [])

  useEffect(() => {
    // 默认选第一个孩子
    if (children.length > 0 && !selectedChild) {
      setSelectedChild(children[0])
    }
  }, [])

  useEffect(() => {
    if (!selectedChild) return
    loadReport(selectedChild.userId)
  }, [selectedChild])

  const handleSelectChild = (child: ChildInfo) => {
    if (selectedChild?.userId === child.userId) return
    // 切换孩子立即移除上一个孩子的周报/错误，避免新请求开始前短暂串孩展示
    setReport(null)
    setError('')
    setLoading(true)
    setSelectedChild(child)
  }

  const loadReport = async (studentUserId: string) => {
    const requestSeq = ++requestSeqRef.current
    setLoading(true)
    setError('')
    setReport(null)
    try {
      const res = await getReport(studentUserId)
      // 仅当前最新请求可更新页面，忽略切换孩子后的迟到响应/失败
      if (requestSeq !== requestSeqRef.current) return
      // F-04：request 已解包 data，直接使用返回值
      setReport(res)
    } catch (err) {
      if (requestSeq !== requestSeqRef.current) return
      setError(err instanceof Error ? err.message : '加载失败')
    } finally {
      if (requestSeq === requestSeqRef.current) {
        setLoading(false)
      }
    }
  }

  const handleLogout = () => {
    clearAuth()
    redirectTo('/')
  }

  // F4：emoji/label 单一源 shared emotionMeta（周报键兼容英文码值与中文标签两种格式，未知兜底🫧）
  const emotionEmoji = (label: string): string => toEmoji(label) || '🫧'

  return (
    <View className="container report-page">
      {/* 头部 */}
      <View className="report-header">
        <View>
          <Text className="page-title">情绪周报</Text>
          <Text className="page-subtitle">{user?.displayName || '家长'}，您好</Text>
        </View>
        <Button className="logout-btn" onClick={handleLogout}>退出</Button>
      </View>

      {/* 多孩子切换 */}
      {children.length > 1 && (
        <View className="child-tabs">
          {children.map(c => (
            <Button
              key={c.userId}
              className={`child-tab ${selectedChild?.userId === c.userId ? 'active' : ''}`}
              onClick={() => handleSelectChild(c)}
            >
              {c.nickname}
            </Button>
          ))}
        </View>
      )}

      {/* BUG-P-P06-01：无绑定孩子时展示空态（原永久"加载中"） */}
      {!loading && children.length === 0 && (
        <View className="card empty-card">
          <Text>📭 暂无绑定孩子，请先在学校端完成孩子绑定</Text>
        </View>
      )}

      {loading && children.length > 0 && <View className="loading-area">加载中...</View>}
      {error && <View className="error-area">{error}</View>}

      {report && !loading && (
        <View className="report-content">
          {/* OBS-P-03-01：周报日期范围（近 7 天） */}
          {report.weekStart && (
            <Text className="report-date">
              统计周期：{formatWeekRange(report.weekStart)}
            </Text>
          )}

          {/* 概览卡片 */}
          <View className="card summary-card">
            <View className="summary-row">
              <View className="summary-item">
                <Text className="summary-value">{report.sessionCount || 0}</Text>
                <Text className="summary-label">本周对话</Text>
              </View>
              <View className="summary-item">
                <Text className="summary-value">{report.totalTurns || 0}</Text>
                <Text className="summary-label">对话轮次</Text>
              </View>
              <View className="summary-item">
                <Text className="summary-value risk-badge" data-level={report.maxRiskLevel}>
                  {report.riskLabel || '良好'}
                </Text>
                <Text className="summary-label">整体状态</Text>
              </View>
            </View>
          </View>

          {/* 情绪分布 */}
          {report.emotionDistribution && Object.keys(report.emotionDistribution).length > 0 && (
            <View className="card">
              <Text className="card-title">情绪分布</Text>
              <View className="emotion-list">
                {Object.entries(report.emotionDistribution).map(([label, count]) => (
                  <View key={label} className="emotion-item">
                    <Text className="emotion-emoji">{emotionEmoji(label)}</Text>
                    <Text className="emotion-label">{toZhLabel(label)}</Text>
                    <Text className="emotion-count">{count} 次</Text>
                  </View>
                ))}
              </View>
            </View>
          )}

          {/* OBS-P-03-01：AI 建议（规则化生成，非 LLM） */}
          {report.aiAdvice && (
            <View className="card advice-card">
              <Text className="card-title">💡 本周建议</Text>
              <Text className="advice-text">{report.aiAdvice}</Text>
            </View>
          )}

          {/* 无数据提示 */}
          {(!report.sessionCount || report.sessionCount === 0) && (
            <View className="card empty-card">
              <Text>📭 本周暂无对话记录</Text>
              <Text className="hint-text">孩子使用 AI 对话后，这里会显示情绪周报</Text>
            </View>
          )}

          {/* 底部操作 */}
          <View className="report-actions">
            <Button className="btn-secondary" onClick={() => navigateTo('/consent')}>
              数据授权管理
            </Button>
          </View>
        </View>
      )}
    </View>
  )
}
