/**
 * doing/85 TOC-001：toC 家庭账号注册/登录页
 * 路由：/toc/login
 * 手机号验证码注册/登录（独立于校园体系）；演示环境验证码回显；
 * 登录成功后跳转家庭档案页（/toc/profiles）。
 */
import { useEffect, useRef, useState } from 'react'
import { View, Text, Input, Button } from '@tarojs/components'
import Taro from '@tarojs/taro'
import { validateTocPhone, validateTocCode } from '../../utils/tocAuth'
import {
  sendTocCode,
  tocRegister,
  tocLogin,
  saveTocSession,
} from '../../services/toc'
import './index.scss'

/** Taro Input 值兼容（detail.value / target.value，doing/73 踩坑清单同类） */
function inputValue(e: unknown): string {
  const ev = e as { detail?: { value?: string }; target?: { value?: string } }
  return ev.detail?.value ?? ev.target?.value ?? ''
}

export default function TocLoginPage() {
  const [phone, setPhone] = useState('')
  const [code, setCode] = useState('')
  const [echoCode, setEchoCode] = useState('')
  const [cooldown, setCooldown] = useState(0)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [sendingCode, setSendingCode] = useState(false)
  const sendingCodeRef = useRef(false)
  const authInFlightRef = useRef(false)
  const mountedRef = useRef(true)
  const latestPhoneRef = useRef('')
  // F-11（doing/98）：倒计时 interval 挂 ref，卸载时清理（原局部变量 timer 泄漏 → 卸载后仍 setState）
  const cooldownTimerRef = useRef<ReturnType<typeof setInterval> | null>(null)
  useEffect(() => {
    mountedRef.current = true
    return () => {
      mountedRef.current = false
      if (cooldownTimerRef.current) {
        clearInterval(cooldownTimerRef.current)
        cooldownTimerRef.current = null
      }
    }
  }, [])

  const clearCooldown = () => {
    if (cooldownTimerRef.current) {
      clearInterval(cooldownTimerRef.current)
      cooldownTimerRef.current = null
    }
    setCooldown(0)
  }

  const handlePhoneInput = (e: unknown) => {
    const value = inputValue(e)
    if (value === latestPhoneRef.current) return
    latestPhoneRef.current = value
    setPhone(value)
    // TOC-UP-045：切换手机号后旧号码的回显验证码与倒计时不再适用，清理并允许为新号码重新获取
    setEchoCode('')
    clearCooldown()
  }

  const handleSendCode = async () => {
    // 请求在途锁定：防止快速重复点击重复发送验证码/创建多个倒计时定时器
    if (sendingCodeRef.current) return
    setError('')
    const phoneError = validateTocPhone(phone)
    if (phoneError) {
      setError(phoneError)
      return
    }
    sendingCodeRef.current = true
    setSendingCode(true)
    const requestedPhone = phone.trim()
    // TOC-UP-045：响应迟到时若已切换手机号或页面已卸载，视为过期响应，不污染当前表单状态
    const isCurrentRequest = () =>
      mountedRef.current && latestPhoneRef.current.trim() === requestedPhone
    try {
      const result = await sendTocCode(requestedPhone)
      if (!isCurrentRequest()) return
      setEchoCode(result.code ?? '')
      setCooldown(60)
      if (cooldownTimerRef.current) clearInterval(cooldownTimerRef.current)
      cooldownTimerRef.current = setInterval(() => {
        setCooldown((c) => {
          if (c <= 1) {
            if (cooldownTimerRef.current) clearInterval(cooldownTimerRef.current)
            return 0
          }
          return c - 1
        })
      }, 1000)
    } catch (e) {
      if (isCurrentRequest()) {
        setError(e instanceof Error ? e.message : '发送失败')
      }
    } finally {
      sendingCodeRef.current = false
      if (mountedRef.current) setSendingCode(false)
    }
  }

  const doAuth = async (mode: 'register' | 'login') => {
    // 登录/注册共享在途锁：防止重复点击或登录期间点注册造成并发会话请求
    if (authInFlightRef.current) return
    setError('')
    const phoneError = validateTocPhone(phone)
    if (phoneError) {
      setError(phoneError)
      return
    }
    const codeError = validateTocCode(code)
    if (codeError) {
      setError(codeError)
      return
    }
    authInFlightRef.current = true
    setLoading(true)
    try {
      const session = mode === 'register'
        ? await tocRegister(phone.trim(), code.trim())
        : await tocLogin(phone.trim(), code.trim())
      saveTocSession(session)
      Taro.navigateTo({ url: '/pages/toc-profiles/index' })
    } catch (e) {
      setError(e instanceof Error ? e.message : '操作失败')
    } finally {
      authInFlightRef.current = false
      setLoading(false)
    }
  }

  return (
    <View className='toc-login'>
      <View className='toc-login__header'>
        <Text className='toc-login__title'>波波小伙伴</Text>
        <Text className='toc-login__subtitle'>家庭版 · 手机号注册/登录</Text>
      </View>
      <View className='toc-login__form'>
        <Input
          className='toc-login__input'
          type='number'
          maxlength={11}
          placeholder='请输入手机号'
          value={phone}
          onInput={handlePhoneInput}
        />
        <View className='toc-login__row'>
          <Input
            className='toc-login__input toc-login__input--code'
            type='number'
            maxlength={6}
            placeholder='请输入验证码'
            value={code}
            onInput={(e) => setCode(inputValue(e))}
          />
          <Button
            className='toc-login__code-btn'
            size='mini'
            disabled={cooldown > 0 || sendingCode}
            onClick={() => void handleSendCode()}
          >
            {sendingCode ? '发送中...' : cooldown > 0 ? `${cooldown}s` : '获取验证码'}
          </Button>
        </View>
        {echoCode ? (
          <Text className='toc-login__echo'>演示环境验证码：{echoCode}</Text>
        ) : null}
        {error ? <Text className='toc-login__error'>{error}</Text> : null}
        <Button
          className='toc-login__submit'
          type='primary'
          loading={loading}
          disabled={loading}
          onClick={() => void doAuth('login')}
        >
          登录
        </Button>
        <Button
          className='toc-login__submit toc-login__submit--ghost'
          loading={loading}
          disabled={loading}
          onClick={() => void doAuth('register')}
        >
          注册新账号
        </Button>
      </View>
    </View>
  )
}
