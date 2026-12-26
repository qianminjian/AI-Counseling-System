/**
 * doing/85 TOC-001/002：toC 登录/档案表单校验纯函数测试
 * 覆盖：手机号（空/非 11 位/合法）、验证码（空/非 6 位/合法）、昵称（空/合法）。
 */
import { describe, it, expect } from 'vitest'
import { validateTocPhone, validateTocCode, validateTocNickname, validateTocAge, validateTocInterests } from '../utils/tocAuth'

describe('validateTocPhone', () => {
  it('空手机号拒绝', () => {
    expect(validateTocPhone('')).toBe('请输入手机号')
  })

  it('非 11 位手机号拒绝', () => {
    expect(validateTocPhone('123')).toBe('请输入 11 位手机号')
    expect(validateTocPhone('138001380001')).toBe('请输入 11 位手机号')
  })

  it('合法手机号通过', () => {
    expect(validateTocPhone('13800138000')).toBeNull()
  })
})

describe('validateTocCode', () => {
  it('空验证码拒绝', () => {
    expect(validateTocCode('')).toBe('请输入验证码')
  })

  it('非 6 位验证码拒绝', () => {
    expect(validateTocCode('12345')).toBe('请输入 6 位验证码')
  })

  it('6 位验证码通过', () => {
    expect(validateTocCode('123456')).toBeNull()
  })
})

describe('validateTocNickname', () => {
  it('空昵称拒绝', () => {
    expect(validateTocNickname('')).toBe('昵称必填')
    expect(validateTocNickname('  ')).toBe('昵称必填')
  })

  it('合法昵称通过', () => {
    expect(validateTocNickname('小明')).toBeNull()
  })

  it('超长昵称拒绝（TOC-UP-023）', () => {
    expect(validateTocNickname('名'.repeat(50))).toBeNull()
    expect(validateTocNickname('名'.repeat(51))).toBe('昵称不能超过 50 个字符')
  })
})

describe('validateTocInterests（TOC-UP-023）', () => {
  it('空值/空白允许（不设置）', () => {
    expect(validateTocInterests('')).toBeNull()
    expect(validateTocInterests('  ')).toBeNull()
  })

  it('合法与 500 字兴趣通过', () => {
    expect(validateTocInterests('恐龙,画画')).toBeNull()
    expect(validateTocInterests('兴'.repeat(500))).toBeNull()
  })

  it('超长兴趣拒绝（对齐后端 500 字上限）', () => {
    expect(validateTocInterests('兴'.repeat(501))).toBe('兴趣内容不能超过 500 个字符')
  })
})

describe('validateTocAge（TOC-UP-022）', () => {
  it('空值或空白表示不设置，通过', () => {
    expect(validateTocAge('')).toBeNull()
    expect(validateTocAge('  ')).toBeNull()
  })

  it('1-18 整数合法通过', () => {
    expect(validateTocAge('1')).toBeNull()
    expect(validateTocAge('8')).toBeNull()
    expect(validateTocAge('18')).toBeNull()
  })

  it('非整数/小数提示格式不正确', () => {
    expect(validateTocAge('abc')).toBe('年龄格式不正确')
    expect(validateTocAge('1.5')).toBe('年龄格式不正确')
    expect(validateTocAge('-1')).toBe('年龄格式不正确')
  })

  it('越界整数提示范围错误', () => {
    expect(validateTocAge('0')).toBe('年龄需在 1-18 之间')
    expect(validateTocAge('19')).toBe('年龄需在 1-18 之间')
  })
})
