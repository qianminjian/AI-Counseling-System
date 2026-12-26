/**
 * doing/85 TOC-007：toC 隐私控制页
 * 路由：/toc/privacy
 * 数据清单查看 + 删除全部家庭数据（不可逆，二次确认）。
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import { View, Text, Button } from '@tarojs/components'
import Taro from '@tarojs/taro'
import {
  getTocPrivacyOverview,
  deleteTocPrivacyData,
  clearTocSession,
  type TocPrivacyOverview,
} from '../../services/toc'
import './index.scss'

export default function TocPrivacyPage() {
  const [overview, setOverview] = useState<TocPrivacyOverview | null>(null)
  const [error, setError] = useState('')
  // F-12（doing/98）：删除成功提示独立状态（原写入 error 字段以红色错误样式渲染成功结果，语义错位）
  const [notice, setNotice] = useState('')
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [deleted, setDeleted] = useState(false)
  const [sessionCleanupError, setSessionCleanupError] = useState('')
  const [redirectError, setRedirectError] = useState('')
  const deletingRef = useRef(false)
  // TOC-UP-030：删除成功后使迟到/卸载后的清单响应失效，避免旧数据回填
  const deletedRef = useRef(false)
  const loadSeqRef = useRef(0)

  const load = useCallback(async () => {
    const seq = ++loadSeqRef.current
    try {
      const data = await getTocPrivacyOverview()
      if (seq === loadSeqRef.current && !deletedRef.current) setOverview(data)
    } catch (e) {
      if (seq === loadSeqRef.current && !deletedRef.current) {
        setError(e instanceof Error ? e.message : '数据加载失败')
      }
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  useEffect(() => () => {
    loadSeqRef.current += 1
  }, [])

  const navigateToLogin = async () => {
    setRedirectError('')
    try {
      await Taro.reLaunch({ url: '/pages/toc-login/index' })
    } catch {
      setRedirectError('页面跳转失败，请点击“前往登录页”重试')
    }
  }

  const tryClearSession = (): boolean => {
    // 注意：H5 sessionStorageImpl.remove 内部吞掉 SecurityError，静默失败无法可靠检测；
    // 此 catch 仅覆盖 clearTocSession 同步抛出异常（如未来适配器/异常路径），不宣称能检测所有清理失败。
    try {
      clearTocSession()
      setSessionCleanupError('')
      return true
    } catch {
      setSessionCleanupError('数据已删除，但本地登录状态清理失败，请重试清理或清除浏览器站点数据后重新登录')
      return false
    }
  }

  const handleDelete = async () => {
    if (deletingRef.current) return
    deletingRef.current = true
    setDeleting(true)
    let result: Record<string, unknown> | null = null
    try {
      result = await deleteTocPrivacyData()
    } catch (e) {
      setError(e instanceof Error ? e.message : '删除失败')
      setDeleting(false)
      deletingRef.current = false
      return
    }
    setError('')
    deletedRef.current = true
    loadSeqRef.current += 1
    setOverview(null)
    // F-12：成功提示走 notice（正常文案样式），不再写 error
    setNotice(`数据已删除且不可恢复（${String(result?.accountStatus ?? '')}）`)
    setConfirmOpen(false)
    setDeleted(true)
    setDeleting(false)
    deletingRef.current = false
    // 删除已成功：本地清理/跳转失败不得反向误报为删除失败或诱导重复删除
    if (tryClearSession()) {
      await navigateToLogin()
    }
  }

  const handleRetryLogin = async () => {
    if (sessionCleanupError && !tryClearSession()) {
      return
    }
    await navigateToLogin()
  }

  return (
    <View className='toc-privacy'>
      <Text className='toc-privacy__back' onClick={() => Taro.navigateTo({ url: '/pages/toc-profiles/index' })}>返回档案</Text>
      <Text className='toc-privacy__title'>隐私控制</Text>
      {notice ? <Text className='toc-privacy__notice'>{notice}</Text> : null}
      {error ? <Text className='toc-privacy__error'>{error}</Text> : null}

      {overview && (
        <View className='toc-privacy__card'>
          <Text className='toc-privacy__label'>账号：{overview.phone}</Text>
          <Text className='toc-privacy__label'>孩子档案：{overview.profileCount} 个</Text>
          <Text className='toc-privacy__label'>绑定设备：{overview.deviceCount} 台</Text>
          <Text className='toc-privacy__note'>{overview.dataRetentionNote}</Text>
        </View>
      )}

      {deleted ? (
        <View className='toc-privacy__card'>
          <Text className='toc-privacy__danger-title'>数据已删除</Text>
          <Text className='toc-privacy__note'>账号已禁用，本页操作已结束。</Text>
          {sessionCleanupError ? <Text className='toc-privacy__error'>{sessionCleanupError}</Text> : null}
          {redirectError ? <Text className='toc-privacy__error'>{redirectError}</Text> : null}
          <Button className='toc-privacy__danger-btn' onClick={() => void handleRetryLogin()}>
            {sessionCleanupError ? '重试清理并前往登录页' : '前往登录页'}
          </Button>
        </View>
      ) : (
        <View className='toc-privacy__card toc-privacy__card--danger'>
          <Text className='toc-privacy__danger-title'>删除全部数据</Text>
          <Text className='toc-privacy__note'>
            将解绑全部设备、删除全部孩子档案并禁用账号，操作不可逆。
          </Text>
          {!confirmOpen ? (
            <Button
              className='toc-privacy__danger-btn'
              loading={deleting}
              onClick={() => setConfirmOpen(true)}
            >
              删除全部数据
            </Button>
          ) : (
            <View className='toc-privacy__confirm'>
              <Text className='toc-privacy__confirm-hint'>确认删除？此操作不可恢复</Text>
              <View className='toc-privacy__confirm-actions'>
                <Button size='mini' disabled={deleting} onClick={() => { if (!deleting) setConfirmOpen(false) }}>取消</Button>
                <Button size='mini' type='warn' loading={deleting} disabled={deleting} onClick={() => void handleDelete()}>
                  确认删除
                </Button>
              </View>
            </View>
          )}
        </View>
      )}
    </View>
  )
}
