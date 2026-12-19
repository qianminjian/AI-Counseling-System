/**
 * doing/102：toC 孩子「成长观察」页（陪伴聊天评估结果，非医疗诊断）
 * 路由：/toc/assessment?profileId={profileId}
 * 仅展示摘要级等级/维度/建议/预警；绝不展示原始对话。
 */
import { useCallback, useEffect, useState } from 'react'
import { View, Text } from '@tarojs/components'
import Taro, { useRouter } from '@tarojs/taro'
import { getTocAssessment, type TocAssessment } from '../../services/toc'
import './index.scss'

export default function TocAssessmentPage() {
  const router = useRouter()
  const profileId = router.params?.profileId ?? ''
  const [data, setData] = useState<TocAssessment | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const load = useCallback(async () => {
    if (!profileId) {
      setError('缺少孩子档案信息')
      setLoading(false)
      return
    }
    setLoading(true)
    setError('')
    try {
      setData(await getTocAssessment(profileId))
    } catch (e) {
      setError(e instanceof Error ? e.message : '成长观察加载失败')
    } finally {
      setLoading(false)
    }
  }, [profileId])

  useEffect(() => {
    void load()
  }, [load])

  return (
    <View className='toc-assessment'>
      <Text className='toc-assessment__back' onClick={() => Taro.navigateTo({ url: '/pages/toc-profiles/index' })}>返回</Text>
      <Text className='toc-assessment__title'>成长观察</Text>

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
