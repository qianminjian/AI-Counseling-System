/**
 * doing/102：toC 孩子「成长观察」页（陪伴聊天评估结果，非医疗诊断）
 * 路由：/toc/assessment?profileId={profileId}
 * 仅展示摘要级等级/维度/建议/预警/趋势/周报；绝不展示原始对话。
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import { View, Text } from '@tarojs/components'
import Taro, { useRouter } from '@tarojs/taro'
import {
  getTocAssessment,
  getTocAssessmentWeekly,
  type TocAssessment,
  type TocAssessmentWeeklyReport,
} from '../../services/toc'
import './index.scss'

const DIRECTION_TEXT: Record<string, string> = {
  improving: '和上一周相比，整体状态有所好转',
  worsening: '和上一周相比，需要更多关注和陪伴',
  stable: '和上一周相比，整体状态大致平稳',
  insufficient_data: '目前数据还不够，继续日常陪伴就能看到变化',
}

function shortDate(iso?: string): string {
  if (!iso) return ''
  const date = iso.slice(0, 10)
  return /^\d{4}-\d{2}-\d{2}$/.test(date) ? date.slice(5).replace('-', '/') : iso
}

function percent(ratio?: number): string {
  const value = typeof ratio === 'number' && Number.isFinite(ratio) ? ratio : 0
  return `${Math.round(value * 100)}%`
}

export default function TocAssessmentPage() {
  const router = useRouter()
  const profileId = router.params?.profileId ?? ''
  const [data, setData] = useState<TocAssessment | null>(null)
  const [weeklyReport, setWeeklyReport] = useState<TocAssessmentWeeklyReport | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [weeklyUnavailable, setWeeklyUnavailable] = useState(false)
  const loadSeqRef = useRef(0)

  const load = useCallback(async () => {
    if (!profileId) {
      // TOC-UP-029：使在途旧请求失效，避免迟到响应覆盖缺少档案错误态
      loadSeqRef.current += 1
      setData(null)
      setWeeklyReport(null)
      setWeeklyUnavailable(false)
      setError('缺少孩子档案信息')
      setLoading(false)
      return
    }
    const seq = ++loadSeqRef.current
    setLoading(true)
    setError('')
    setWeeklyUnavailable(false)
    try {
      const [assessment, weekly] = await Promise.all([
        getTocAssessment(profileId),
        getTocAssessmentWeekly(profileId).catch(() => {
          if (seq === loadSeqRef.current) setWeeklyUnavailable(true)
          return null
        }),
      ])
      if (seq !== loadSeqRef.current) return
      setData(assessment)
      setWeeklyReport(weekly)
    } catch (e) {
      if (seq !== loadSeqRef.current) return
      setData(null)
      setWeeklyReport(null)
      setError(e instanceof Error ? e.message : '成长观察加载失败')
    } finally {
      if (seq === loadSeqRef.current) setLoading(false)
    }
  }, [profileId])

  useEffect(() => {
    void load()
  }, [load])

  useEffect(() => () => {
    loadSeqRef.current += 1
  }, [])

  const trends = data?.trends
  const comparison = trends?.comparison
  const monthly = trends?.monthly

  return (
    <View className='toc-assessment'>
      <Text className='toc-assessment__back' onClick={() => Taro.navigateTo({ url: '/pages/toc-profiles/index' })}>返回</Text>
      <Text className='toc-assessment__title'>成长观察</Text>
      <Text className='toc-assessment__ai-label'>本页内容由 AI 生成，仅供家长参考</Text>

      {loading ? <Text className='toc-assessment__hint'>正在生成成长观察…</Text> : null}
      {error ? <Text className='toc-assessment__error'>{error}</Text> : null}

      {data && !loading ? (
        <View>
          <View className='toc-assessment__card toc-assessment__overview'>
            <Text className='toc-assessment__name'>{data.nickname}</Text>
            <Text className={`toc-assessment__level toc-assessment__level--${data.level}`}>
              {data.levelLabel}
            </Text>
            <Text className='toc-assessment__summary'>{data.summary}</Text>
          </View>

          {data.alerts && data.alerts.length > 0 ? (
            <View className='toc-assessment__card toc-assessment__alerts'>
              <Text className='toc-assessment__section-title'>温馨提醒</Text>
              {data.alerts.map((alert, idx) => (
                <View key={`${alert.level}-${idx}`} className='toc-assessment__alert'>
                  <Text className='toc-assessment__alert-title'>{alert.title}</Text>
                  <Text className='toc-assessment__alert-message'>{alert.message}</Text>
                </View>
              ))}
            </View>
          ) : null}

          {trends ? (
            <View className='toc-assessment__card toc-assessment__trends'>
              <Text className='toc-assessment__section-title'>近 4 周变化</Text>
              {comparison ? (
                <Text className={`toc-assessment__comparison toc-assessment__comparison--${comparison.direction}`}>
                  {DIRECTION_TEXT[comparison.direction] ?? DIRECTION_TEXT.insufficient_data}
                </Text>
              ) : null}
              {(trends.weekly || []).map((week, idx) => (
                <View key={`${week.weekStart}-${idx}`} className='toc-assessment__week-row'>
                  <View className='toc-assessment__week-head'>
                    <Text className='toc-assessment__week-label'>
                      {shortDate(week.weekStart)} - {shortDate(week.weekEnd)}
                    </Text>
                    <Text className={`toc-assessment__week-level toc-assessment__week-level--${week.level}`}>
                      {week.levelLabel}
                    </Text>
                  </View>
                  <Text className='toc-assessment__week-detail'>
                    陪伴 {week.sessions} 次 · 对话 {week.turns} 轮 · 负面占比 {percent(week.negativeRatio)}
                    {week.riskEvents > 0 ? ` · 需留意 ${week.riskEvents} 次` : ''}
                  </Text>
                </View>
              ))}
              {monthly ? (
                <Text className='toc-assessment__monthly'>
                  近 {monthly.days} 天：{monthly.levelLabel} · 陪伴 {monthly.sessions} 次 · 对话 {monthly.turns} 轮 · 负面占比 {percent(monthly.negativeRatio)}
                </Text>
              ) : null}
              {typeof trends.observationCount === 'number' ? (
                <Text className='toc-assessment__observation-count'>
                  已记录 {trends.observationCount} 条成长观察
                </Text>
              ) : null}
            </View>
          ) : null}

          {weeklyReport ? (
            <View className='toc-assessment__card toc-assessment__weekly'>
              <Text className='toc-assessment__section-title'>本周成长周报</Text>
              {weeklyReport.period ? (
                <Text className='toc-assessment__weekly-period'>
                  报告周期：{shortDate(weeklyReport.period.start)} - {shortDate(weeklyReport.period.end)}（近 {weeklyReport.period.days} 天）
                </Text>
              ) : null}
              {(weeklyReport.highlights || []).map((highlight, idx) => (
                <Text key={idx} className='toc-assessment__highlight'>· {highlight}</Text>
              ))}
              {weeklyReport.interestEvolution ? (
                <View className='toc-assessment__interests'>
                  {(weeklyReport.interestEvolution.ongoingInterests || []).length > 0 ? (
                    <View className='toc-assessment__interest-row'>
                      <Text className='toc-assessment__interest-label'>持续兴趣</Text>
                      <Text className='toc-assessment__interest-value'>
                        {(weeklyReport.interestEvolution.ongoingInterests || []).join('、')}
                      </Text>
                    </View>
                  ) : null}
                  {(weeklyReport.interestEvolution.newInterests || []).length > 0 ? (
                    <View className='toc-assessment__interest-row'>
                      <Text className='toc-assessment__interest-label'>新发现兴趣</Text>
                      <Text className='toc-assessment__interest-value'>
                        {(weeklyReport.interestEvolution.newInterests || []).join('、')}
                      </Text>
                    </View>
                  ) : null}
                </View>
              ) : null}
            </View>
          ) : null}

          {weeklyUnavailable && !weeklyReport ? (
            <Text className='toc-assessment__weekly-hint'>本周周报暂时无法加载，稍后再试</Text>
          ) : null}

          <View className='toc-assessment__card'>
            <Text className='toc-assessment__section-title'>成长维度</Text>
            {(data.dimensions || []).map((dim) => (
              <View key={dim.key} className='toc-assessment__dimension'>
                <View className='toc-assessment__dimension-head'>
                  <Text className='toc-assessment__dimension-label'>{dim.label}</Text>
                  <Text className='toc-assessment__dimension-status'>{dim.status}</Text>
                </View>
                <Text className='toc-assessment__dimension-detail'>{dim.detail}</Text>
              </View>
            ))}
          </View>

          <View className='toc-assessment__card'>
            <Text className='toc-assessment__section-title'>陪伴小建议</Text>
            {(data.suggestions || []).map((suggestion, idx) => (
              <Text key={idx} className='toc-assessment__suggestion'>· {suggestion}</Text>
            ))}
          </View>

          <Text className='toc-assessment__disclaimer'>{data.disclaimer}</Text>
        </View>
      ) : null}
    </View>
  )
}
