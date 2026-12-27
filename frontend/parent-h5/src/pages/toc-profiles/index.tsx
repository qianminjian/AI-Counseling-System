/**
 * doing/85 TOC-002：toC 家庭档案管理页
 * 路由：/toc/profiles
 * 一账号多孩档案：列表/新建/编辑/删除（数据按家庭账号隔离）。
 */
import { useCallback, useEffect, useRef, useState } from 'react'
import { View, Text, Input, Button } from '@tarojs/components'
import Taro from '@tarojs/taro'
import { validateTocAge, validateTocInterests, validateTocNickname } from '../../utils/tocAuth'
import {
  listTocProfiles,
  createTocProfile,
  updateTocProfile,
  deleteTocProfile,
  clearTocSession,
  type TocChildProfile,
} from '../../services/toc'
import './index.scss'

/** Taro Input 值兼容（detail.value / target.value） */
function inputValue(e: unknown): string {
  const ev = e as { detail?: { value?: string }; target?: { value?: string } }
  return ev.detail?.value ?? ev.target?.value ?? ''
}

export default function TocProfilesPage() {
  const [profiles, setProfiles] = useState<TocChildProfile[]>([])
  const [nickname, setNickname] = useState('')
  const [age, setAge] = useState('')
  const [gender, setGender] = useState('')
  const [interests, setInterests] = useState('')
  const [editingId, setEditingId] = useState('')
  const [error, setError] = useState('')
  const [saving, setSaving] = useState(false)
  const [deletingId, setDeletingId] = useState('')
  const savingRef = useRef(false)
  const deletingIdsRef = useRef<Set<string>>(new Set())
  const loadSeqRef = useRef(0)
  // TOC-UP-035：删除在途时用户可能已切换到编辑另一档案，完成回调需以最新编辑态判断是否清理表单
  const editingIdRef = useRef('')

  const GENDER_OPTIONS = [
    { value: 'MALE', label: '男孩' },
    { value: 'FEMALE', label: '女孩' },
    { value: 'UNSPECIFIED', label: '暂不设置' },
  ] as const

  const load = useCallback(async () => {
    const seq = ++loadSeqRef.current
    try {
      const list = await listTocProfiles()
      if (seq === loadSeqRef.current) setProfiles(list)
    } catch (e) {
      if (seq === loadSeqRef.current) setError(e instanceof Error ? e.message : '档案加载失败')
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  const handleSave = async () => {
    if (savingRef.current) return
    setError('')
    const nicknameError = validateTocNickname(nickname)
    if (nicknameError) {
      setError(nicknameError)
      return
    }
    const ageError = validateTocAge(age)
    if (ageError) {
      setError(ageError)
      return
    }
    const interestsError = validateTocInterests(interests)
    if (interestsError) {
      setError(interestsError)
      return
    }
    savingRef.current = true
    setSaving(true)
    const editingAtSubmit = editingIdRef.current
    try {
      // TOC-UP-015：清空可选字段需显式传 null（undefined 会被 JSON 序列化丢弃，后端无法区分未传与清空）
      const trimmedAge = age.trim()
      const body = {
        nickname: nickname.trim(),
        age: trimmedAge ? Number(trimmedAge) : null,
        gender: gender || null,
        interests: interests.trim() || null,
      }
      if (editingId) {
        await updateTocProfile(editingId, body)
      } else {
        await createTocProfile(body)
      }
      // TOC-UP-042：保存期间用户可能已切换到编辑另一档案，仅在仍处于本次提交的编辑/新建态时重置表单
      if (editingIdRef.current === editingAtSubmit) {
        setNickname('')
        setAge('')
        setGender('')
        setInterests('')
        editingIdRef.current = ''
        setEditingId('')
      }
      void load()
    } catch (e) {
      setError(e instanceof Error ? e.message : '保存失败')
    } finally {
      savingRef.current = false
      setSaving(false)
    }
  }

  const handleEdit = (p: TocChildProfile) => {
    if (deletingIdsRef.current.has(p.profileId)) return
    editingIdRef.current = p.profileId
    setEditingId(p.profileId)
    setNickname(p.nickname)
    setAge(p.age ? String(p.age) : '')
    setGender(p.gender ?? '')
    setInterests(p.interests ?? '')
  }

  const handleDelete = async (profileId: string) => {
    if (deletingIdsRef.current.has(profileId)) return
    // TOC-UP-042：正在保存在途的档案禁止同时删除，避免保存/删除竞态与迟到错误覆盖
    if (savingRef.current && editingIdRef.current === profileId) return
    deletingIdsRef.current.add(profileId)
    setDeletingId(profileId)
    setError('')
    try {
      await deleteTocProfile(profileId)
      if (editingIdRef.current === profileId) {
        editingIdRef.current = ''
        setEditingId('')
        setNickname('')
        setAge('')
        setGender('')
        setInterests('')
      }
      void load()
    } catch (e) {
      setError(e instanceof Error ? e.message : '删除失败')
    } finally {
      deletingIdsRef.current.delete(profileId)
      setDeletingId((current) => (current === profileId ? '' : current))
    }
  }

  const handleLogout = () => {
    clearTocSession()
    Taro.reLaunch({ url: '/pages/toc-login/index' })
  }

  return (
    <View className='toc-profiles'>
      <View className='toc-profiles__header'>
        <Text className='toc-profiles__title'>我的家庭档案</Text>
        <Text className='toc-profiles__logout' onClick={handleLogout}>退出</Text>
      </View>

      <View className='toc-profiles__nav'>
        <Text className='toc-profiles__nav-item' onClick={() => Taro.navigateTo({ url: '/pages/toc-devices/index' })}>我的终端设备</Text>
        <Text className='toc-profiles__nav-item' onClick={() => Taro.navigateTo({ url: '/pages/toc-privacy/index' })}>隐私控制</Text>
      </View>

      <View className='toc-profiles__form'>
        <Input
          className='toc-profiles__input'
          placeholder='孩子昵称（必填）'
          value={nickname}
          onInput={(e) => setNickname(inputValue(e))}
        />
        <Input
          className='toc-profiles__input'
          type='number'
          placeholder='年龄'
          value={age}
          onInput={(e) => setAge(inputValue(e))}
        />
        <View className='toc-profiles__gender'>
          <Text className='toc-profiles__gender-label'>性别</Text>
          {GENDER_OPTIONS.map((g) => (
            <Text
              key={g.value}
              className={'toc-profiles__gender-opt' + (gender === g.value ? ' toc-profiles__gender-opt--active' : '')}
              onClick={() => setGender(g.value)}
            >
              {g.label}
            </Text>
          ))}
        </View>
        <Input
          className='toc-profiles__input'
          placeholder='兴趣（逗号分隔，如：恐龙,画画）'
          value={interests}
          onInput={(e) => setInterests(inputValue(e))}
        />
        {error ? <Text className='toc-profiles__error'>{error}</Text> : null}
        <Button className='toc-profiles__save' type='primary' disabled={saving || (!!editingId && deletingId === editingId)} onClick={() => void handleSave()}>
          {editingId ? '保存修改' : '添加档案'}
        </Button>
      </View>

      <View className='toc-profiles__list'>
        {profiles.length === 0 ? (
          <Text className='toc-profiles__empty'>还没有孩子档案，添加第一个吧</Text>
        ) : (
          profiles.map((p) => (
            <View key={p.profileId} className='toc-profiles__item'>
              <View className='toc-profiles__item-info'>
                <Text className='toc-profiles__item-name'>{p.nickname}</Text>
                <Text className='toc-profiles__item-meta'>
                  {p.age ? `${p.age} 岁` : ''} {p.interests ?? ''}
                </Text>
              </View>
              <View className='toc-profiles__item-actions'>
                <Text
                  className='toc-profiles__item-btn'
                  onClick={() => Taro.navigateTo({ url: `/pages/toc-assessment/index?profileId=${p.profileId}` })}
                >
                  成长观察
                </Text>
                <Text className='toc-profiles__item-btn' onClick={() => handleEdit(p)}>编辑</Text>
                <Text className='toc-profiles__item-btn toc-profiles__item-btn--danger' onClick={() => { if (deletingId !== p.profileId) void handleDelete(p.profileId) }}>{deletingId === p.profileId ? '删除中...' : '删除'}</Text>
              </View>
            </View>
          ))
        )}
      </View>
    </View>
  )
}
