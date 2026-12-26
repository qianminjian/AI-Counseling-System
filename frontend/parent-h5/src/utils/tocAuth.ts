/**
 * doing/85 TOC-001：toC 登录表单校验纯函数
 * 与 84 号 deviceBind 同构：Taro Input（stencil web component）在 jsdom 不可驱动，
 * 校验逻辑抽离为纯函数单独覆盖，UI 组件走按钮/文本可测链路。
 */

/** 手机号校验：合法返回 null，否则返回错误文案。 */
export function validateTocPhone(phone: string): string | null {
  if (!phone || phone.trim() === '') {
    return '请输入手机号'
  }
  if (!/^1\d{10}$/.test(phone.trim())) {
    return '请输入 11 位手机号'
  }
  return null
}

/** 验证码校验：合法返回 null，否则返回错误文案。 */
export function validateTocCode(code: string): string | null {
  if (!code || code.trim() === '') {
    return '请输入验证码'
  }
  if (!/^\d{6}$/.test(code.trim())) {
    return '请输入 6 位验证码'
  }
  return null
}

/** 昵称校验（TOC-002 档案）：非空且不超过 50 字返回 null，否则返回错误文案。 */
export function validateTocNickname(nickname: string): string | null {
  if (!nickname || nickname.trim() === '') {
    return '昵称必填'
  }
  if (nickname.trim().length > 50) {
    return '昵称不能超过 50 个字符'
  }
  return null
}

/** 兴趣校验（TOC-002 档案，TOC-UP-023）：空值允许（不设置）；超过 500 字拒绝（对齐后端）。 */
export function validateTocInterests(interests: string): string | null {
  const trimmed = (interests ?? '').trim()
  if (!trimmed) {
    return null
  }
  if (trimmed.length > 500) {
    return '兴趣内容不能超过 500 个字符'
  }
  return null
}

/** 年龄校验（TOC-002 档案，TOC-UP-022）：空值允许（不设置）；非整数/越界返回错误文案（对齐后端）。 */
export function validateTocAge(age: string): string | null {
  const trimmed = (age ?? '').trim()
  if (!trimmed) {
    return null
  }
  if (!/^\d+$/.test(trimmed)) {
    return '年龄格式不正确'
  }
  const value = Number(trimmed)
  if (value < 1 || value > 18) {
    return '年龄需在 1-18 之间'
  }
  return null
}
