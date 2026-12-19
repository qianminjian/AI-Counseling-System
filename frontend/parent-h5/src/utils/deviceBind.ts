/**
 * CFG-004（doing/84 §四.3）：设备绑定表单校验纯函数
 * 抽离自 DeviceConfigPage（可单测；Taro Input 为 Stencil web component，
 * jsdom 下输入事件无法驱动受控状态，校验逻辑以纯函数形式覆盖）。
 */

/** 绑定表单校验：返回错误消息，合法返回 null */
export function validateBindInput(bindTargetId: string, code: string): string | null {
  if (!bindTargetId.trim()) {
    return '请填写归属 ID'
  }
  if (!/^\d{6}$/.test(code)) {
    return '请输入设备语音播报的 6 位验证码'
  }
  return null
}

/** 设备码字母表（与后端 DeviceCodeUtil.ALPHABET 单源对齐：去 I/O/0/1） */
const DEVICE_CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'

/** 11 位设备码 Luhn mod-32 校验（镜像后端 DeviceCodeUtil.isValid，防手输错误） */
export function validateDeviceCode(rawDeviceCode: string): string | null {
  const deviceCode = rawDeviceCode.trim().toUpperCase()
  if (!deviceCode) {
    return '请输入 11 位设备码'
  }
  if (deviceCode.length !== 11) {
    return '设备码格式不正确（应为 11 位）'
  }
  for (const ch of deviceCode) {
    if (DEVICE_CODE_ALPHABET.indexOf(ch) < 0) {
      return '设备码包含非法字符，请核对机身/屏幕上的 11 位设备码'
    }
  }
  let sum = 0
  for (let i = deviceCode.length - 1; i >= 0; i--) {
    let value = DEVICE_CODE_ALPHABET.indexOf(deviceCode[i])
    const posFromRight = deviceCode.length - i
    if (posFromRight % 2 === 0) {
      value = (value * 2) % 32
    }
    sum += value
  }
  if (sum % 32 !== 0) {
    return '设备码校验失败，请核对 11 位设备码'
  }
  return null
}
