/**
 * doing/85 TOC-003/006：家庭设备管理页
 * 路由：/toc/devices
 * 家庭账号绑定设备列表（FAMILY 绑定）+ 解绑 + 远程管理偏好（音量/音色/对话偏好，
 * 设备端配置拉取时下发）；绑定入口引导扫码配置页（CFG-010 联动）。
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import { View, Text, Button, Input } from '@tarojs/components'
import Taro from '@tarojs/taro'
import { listTocDevices, tocUnbindDevice, getTocPreferences, setTocPreferences, type TocDeviceItem } from '../../services/device'
import { ApiError } from '../../../../shared/src/auth-transport/apiError'
import { validateDeviceCode } from '../../utils/deviceBind'
import './index.scss'

/** Taro Input 值兼容（detail.value / target.value） */
function inputValue(e: unknown): string {
  const ev = e as { detail?: { value?: string }; target?: { value?: string } }
  return ev.detail?.value ?? ev.target?.value ?? ''
}

const VOLUME_OPTIONS = [30, 60, 80]
// doing/100 G-7：对齐后端 VoicePersonaResolver.VALID_PERSONAS（原 qingyu/xiaobobo 非法值会被回落忽略）
const VOICE_OPTIONS = ['xiaoxing', 'bobo', 'yueliang', 'xiaotaiyang']
const DIALOGUE_OPTIONS = ['gentle', 'energetic']
const DEFAULT_PREFS = { volume: 60, voicePersona: 'xiaoxing', dialoguePref: 'gentle' } as const
type PrefLoadState = 'loading' | 'ready' | 'error'

/** 「该设备无偏好设置」= 后端 RESOURCE_NOT_FOUND(10003) + 特定业务文案；其余错误一律视为加载失败，避免用默认值误覆盖已有偏好 */
function isNoPreferencesError(error: unknown): boolean {
  return error instanceof ApiError && error.code === 10003 && error.message.includes('无偏好设置')
}

export default function TocDevicesPage() {
  const [devices, setDevices] = useState<TocDeviceItem[]>([])
  const [error, setError] = useState('')
  // TOC-006 远程管理：偏好设置展开项
  const [prefOpen, setPrefOpen] = useState('')
  const [volume, setVolume] = useState(60)
  const [voicePersona, setVoicePersona] = useState('xiaoxing')
  const [dialoguePref, setDialoguePref] = useState('gentle')
  const [prefMsg, setPrefMsg] = useState('')
  const [saving, setSaving] = useState(false)
  const [prefLoadState, setPrefLoadState] = useState<PrefLoadState>('loading')
  const prefRequestSeq = useRef(0)
  const pendingSavesRef = useRef<Map<string, Promise<void>>>(new Map())
  const [unbindingCode, setUnbindingCode] = useState('')
  const unbindingCodesRef = useRef<Set<string>>(new Set())
  const loadSeqRef = useRef(0)
  // TOC-UP-036：解绑在途时用户可能已切换展开其他设备偏好，完成回调需读取最新展开设备
  const prefOpenRef = useRef('')
  // 绑定新设备入口（手动输入 11 位设备码）
  const [showBindEntry, setShowBindEntry] = useState(false)
  const [deviceCodeInput, setDeviceCodeInput] = useState('')
  const [bindEntryError, setBindEntryError] = useState('')

  const load = useCallback(async () => {
    const seq = ++loadSeqRef.current
    try {
      const list = await listTocDevices()
      if (seq === loadSeqRef.current) setDevices(list)
    } catch (e) {
      if (seq === loadSeqRef.current) setError(e instanceof Error ? e.message : '设备列表加载失败')
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  const handleUnbind = async (deviceCode: string) => {
    if (unbindingCodesRef.current.has(deviceCode)) return
    unbindingCodesRef.current.add(deviceCode)
    setUnbindingCode(deviceCode)
    setError('')
    try {
      await tocUnbindDevice(deviceCode)
      if (prefOpenRef.current === deviceCode) {
        prefRequestSeq.current += 1
        prefOpenRef.current = ''
        setPrefOpen('')
        setPrefMsg('')
        setPrefLoadState('loading')
        setSaving(false)
      }
      void load()
    } catch (e) {
      setError(e instanceof Error ? e.message : '解绑失败')
    } finally {
      unbindingCodesRef.current.delete(deviceCode)
      setUnbindingCode((current) => (current === deviceCode ? '' : current))
    }
  }

  useEffect(() => () => {
    prefRequestSeq.current += 1
  }, [])

  const loadPreferences = useCallback(async (deviceCode: string, requestSeq: number) => {
    // 同一设备旧保存尚在途时，等待其结束再 GET，避免先读到旧值并被后续 PUT 反超
    const pendingSave = pendingSavesRef.current.get(deviceCode)
    if (pendingSave) {
      await pendingSave.catch(() => undefined)
      if (prefRequestSeq.current !== requestSeq) return
    }
    try {
      const prefs = await getTocPreferences(deviceCode)
      if (prefRequestSeq.current !== requestSeq) return
      setVolume(typeof prefs.volume === 'number' ? prefs.volume : DEFAULT_PREFS.volume)
      setVoicePersona(prefs.voicePersona || DEFAULT_PREFS.voicePersona)
      setDialoguePref(prefs.dialoguePref || DEFAULT_PREFS.dialoguePref)
      setPrefLoadState('ready')
    } catch (e) {
      if (prefRequestSeq.current !== requestSeq) return
      if (isNoPreferencesError(e)) {
        setVolume(DEFAULT_PREFS.volume)
        setVoicePersona(DEFAULT_PREFS.voicePersona)
        setDialoguePref(DEFAULT_PREFS.dialoguePref)
        setPrefLoadState('ready')
        return
      }
      setPrefLoadState('error')
    }
  }, [])

  const togglePref = (deviceCode: string) => {
    prefRequestSeq.current += 1
    const requestSeq = prefRequestSeq.current
    setSaving(false)
    if (prefOpenRef.current === deviceCode) {
      prefOpenRef.current = ''
      setPrefOpen('')
      setPrefMsg('')
      return
    }
    prefOpenRef.current = deviceCode
    setPrefOpen(deviceCode)
    setPrefMsg('')
    setPrefLoadState('loading')
    setVolume(DEFAULT_PREFS.volume)
    setVoicePersona(DEFAULT_PREFS.voicePersona)
    setDialoguePref(DEFAULT_PREFS.dialoguePref)
    void loadPreferences(deviceCode, requestSeq)
  }

  const editPref = (deviceCode: string, apply: () => void) => {
    // 保存期间锁定草稿编辑：避免旧请求的成功提示让尚未保存的新草稿看起来已保存
    if (pendingSavesRef.current.has(deviceCode)) return
    apply()
  }

  const handleSavePref = async (deviceCode: string) => {
    if (prefLoadState !== 'ready') return
    // 同一设备禁止并发保存：避免重复 PUT 乱序导致服务端最终值落后于页面最后一次选择
    if (pendingSavesRef.current.has(deviceCode)) return
    const requestSeq = prefRequestSeq.current
    setSaving(true)
    const savePromise = (async () => {
      try {
        await setTocPreferences(deviceCode, { volume, voicePersona, dialoguePref })
        if (prefRequestSeq.current === requestSeq) {
          setPrefMsg('偏好已保存，设备下次拉取配置时生效')
        }
      } catch (e) {
        if (prefRequestSeq.current === requestSeq) {
          setPrefMsg(e instanceof Error ? e.message : '保存失败')
        }
      } finally {
        pendingSavesRef.current.delete(deviceCode)
        if (prefRequestSeq.current === requestSeq) {
          setSaving(false)
        }
      }
    })()
    pendingSavesRef.current.set(deviceCode, savePromise)
    await savePromise
  }

  // 绑定入口：设备屏幕显示 11 位设备码，家长可手动输入（主路径）；扫码机身二维码则直接打开 /p/1/{deviceCode}
  const toggleBindEntry = () => {
    setBindEntryError('')
    setShowBindEntry((v) => !v)
  }

  const goBind = () => {
    const validationError = validateDeviceCode(deviceCodeInput)
    if (validationError) {
      setBindEntryError(validationError)
      return
    }
    Taro.navigateTo({ url: `/pages/device/index?v=1&deviceCode=${deviceCodeInput.trim().toUpperCase()}` })
  }

  return (
    <View className='toc-devices'>
      <View className='toc-devices__header'>
        <Text className='toc-devices__back' onClick={() => Taro.navigateTo({ url: '/pages/toc-profiles/index' })}>返回</Text>
        <Text className='toc-devices__title'>我的终端设备</Text>
        <Button className='toc-devices__add' size='mini' onClick={toggleBindEntry}>绑定新设备</Button>
      </View>

      {showBindEntry ? (
        <View className='toc-devices__bind-entry'>
          <Text className='toc-devices__empty-hint'>请输入设备屏幕显示的 11 位设备码（或使用手机相机扫描设备二维码）</Text>
          <Input
            className='toc-devices__bind-input'
            placeholder='请输入 11 位设备码'
            maxlength={11}
            value={deviceCodeInput}
            onInput={(e) => setDeviceCodeInput(inputValue(e))}
          />
          {bindEntryError ? <Text className='toc-devices__error'>{bindEntryError}</Text> : null}
          <Button className='toc-devices__add' size='mini' onClick={goBind}>开始绑定</Button>
        </View>
      ) : null}

      {error ? <Text className='toc-devices__error'>{error}</Text> : null}

      <View className='toc-devices__list'>
        {devices.length === 0 ? (
          <View className='toc-devices__empty'>
            <Text>还没有绑定设备</Text>
            <Text className='toc-devices__empty-hint'>请点击「绑定新设备」输入设备码，或扫描设备二维码开始配置（/p/1/{'{deviceCode}'}）</Text>
          </View>
        ) : (
          devices.map((d) => (
            <View key={d.deviceCode}>
              <View className='toc-devices__item'>
                <View className='toc-devices__item-info'>
                  <Text className='toc-devices__item-code'>{d.deviceCode}</Text>
                  <Text className='toc-devices__item-meta'>
                    {d.deviceType} · {d.online ? '在线' : '离线'} · {d.firmwareVersion ?? ''}
                  </Text>
                </View>
                <View className='toc-devices__item-actions'>
                  <Text className='toc-devices__item-btn' onClick={() => togglePref(d.deviceCode)}>偏好</Text>
                  <Text className='toc-devices__item-btn toc-devices__item-btn--danger' onClick={() => { if (unbindingCode !== d.deviceCode) void handleUnbind(d.deviceCode) }}>{unbindingCode === d.deviceCode ? '解绑中...' : '解绑'}</Text>
                </View>
              </View>
              {prefOpen === d.deviceCode ? (
                <View className='toc-devices__pref'>
                  {prefLoadState === 'loading' ? (
                    <Text className='toc-devices__pref-msg'>正在加载偏好…</Text>
                  ) : prefLoadState === 'error' ? (
                    <Text className='toc-devices__error'>偏好加载失败，请稍后重试</Text>
                  ) : (
                    <View>
                  <Text className='toc-devices__pref-label'>音量（0-100）：{volume}</Text>
                  <View className='toc-devices__pref-options'>
                    {VOLUME_OPTIONS.map((v) => (
                      <Text
                        key={v}
                        className={'toc-devices__pref-opt' + (volume === v ? ' toc-devices__pref-opt--active' : '')}
                        onClick={() => editPref(d.deviceCode, () => setVolume(v))}
                      >
                        {v}
                      </Text>
                    ))}
                  </View>
                  <Text className='toc-devices__pref-label'>音色</Text>
                  <View className='toc-devices__pref-options'>
                    {VOICE_OPTIONS.map((v) => (
                      <Text
                        key={v}
                        className={'toc-devices__pref-opt' + (voicePersona === v ? ' toc-devices__pref-opt--active' : '')}
                        onClick={() => editPref(d.deviceCode, () => setVoicePersona(v))}
                      >
                        {v}
                      </Text>
                    ))}
                  </View>
                  <Text className='toc-devices__pref-label'>对话偏好</Text>
                  <View className='toc-devices__pref-options'>
                    {DIALOGUE_OPTIONS.map((v) => (
                      <Text
                        key={v}
                        className={'toc-devices__pref-opt' + (dialoguePref === v ? ' toc-devices__pref-opt--active' : '')}
                        onClick={() => editPref(d.deviceCode, () => setDialoguePref(v))}
                      >
                        {v}
                      </Text>
                    ))}
                  </View>
                  <Button className='toc-devices__pref-save' size='mini' disabled={saving} onClick={() => void handleSavePref(d.deviceCode)}>
                    保存偏好
                  </Button>
                  {prefMsg ? <Text className='toc-devices__pref-msg'>{prefMsg}</Text> : null}
                    </View>
                  )}
                </View>
              ) : null}
            </View>
          ))
        )}
      </View>
    </View>
  )
}
