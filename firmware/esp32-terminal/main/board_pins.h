#pragma once
#include "driver/gpio.h"

/* 板级引脚单一事实源：官方例程 BSP `esp32_s3_szp.h`（已复用：I2C/I2S/LCD/触摸/IO 扩展等）。
 * 本文件仅保留应用层直接使用的按键/LED 引脚，避免与 BSP 重复定义。
 */
#define PIN_BOOT_BUTTON   GPIO_NUM_0    /* 按下为低 */
#define PIN_LED           GPIO_NUM_48
