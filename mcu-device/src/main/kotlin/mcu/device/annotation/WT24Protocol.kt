package mcu.device.annotation

import mcu.annotation.*

/**
 * WT24 格子柜锁控板协议（注解版）。
 *
 * 帧格式（不定长，XOR 校验）：
 * ```
 * CMD(1) ADDR(1) [LOCK#/DATA...] [FIXED/FEATURE](1) XOR(1)
 * ```
 * - CMD: 80=读状态, 8A=开锁, 90=组合开锁
 * - ADDR: 01~0F（拨码开关）
 * - LOCK#: 01~18（1~24），00=全部
 * - 校验: XOR 异或，初值 0，覆盖整帧除校验字节
 *
 * 无帧头，无长度字段，帧长由命令隐式决定。
 * 该协议将地址视为 prefixBytes。
 */
@McuProtocol(
    header = [],
    length = LengthField(size = 0),
    checksum = ChecksumField(type = ChecksumType.XOR, target = ChecksumTarget.ALL),
    prefixBytes = [],
)
sealed interface WT24Protocol {

    // ═════════════════════════════════════════════════════════
    //  状态查询 80H
    // ═════════════════════════════════════════════════════════

    /** 读单锁状态 80H（命令+地址+锁编号+固定0x33+XOR） */
    @Request(command = 0x80)
    data class ReadLock(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val lockIndex: UByte,
    ) : McuCommand, McuMessage

    /** 读全部锁状态 80H（地址+0x00+0x33） */
    @Request(command = 0x80)
    data class ReadAll(@Field(order = 0) val addr: UByte) : McuCommand, McuMessage

    /** 单锁状态回复（5字节：CMD ADDR LOCK STATUS XOR） */
    @Response(command = 0x80)
    data class SingleLockStatus(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val lockIndex: UByte,
        @Field(order = 2) val status: UByte, // 0x00=开, 0x11=闭合, 0x02=未接, 0x03=过载
    ) : McuMessage {
        val isClosed: Boolean get() = status == 0x11u.toUByte()
        val isOpen: Boolean get() = status == 0x00u.toUByte()
        val isFault: Boolean get() = status == 0x02u.toUByte() || status == 0x03u.toUByte()
    }

    /** 全部锁状态回复（7字节：CMD ADDR B24-17 B16-9 B8-1 FEATURE XOR） */
    @Response(command = 0x80)
    data class AllStatusReport(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val bitmap24_17: UByte,
        @Field(order = 2) val bitmap16_9: UByte,
        @Field(order = 3) val bitmap8_1: UByte,
        @Field(order = 4) val feature: UByte,
    ) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  开锁 8AH
    // ═════════════════════════════════════════════════════════

    /** 开单锁 8AH */
    @Request(command = 0x8A)
    data class OpenLock(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val lockIndex: UByte,
    ) : McuCommand, McuMessage

    /** 全开 8AH（lockIndex=00） */
    @Request(command = 0x8A)
    data class OpenAll(@Field(order = 0) val addr: UByte) : McuCommand, McuMessage

    /** 开锁结果 8AH 回复 */
    @Response(command = 0x8A)
    data class OpenLockResult(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val lockIndex: UByte,
        @Field(order = 2) val status: UByte, // 0x00=ok, 0x11=未弹开, 0x02=断线, 0x03=过载
    ) : McuMessage {
        val isSuccess: Boolean get() = status == 0x00u.toUByte()
        val errorMessage: String? get() = when (status.toInt()) {
            0x00 -> null
            0x11 -> "锁未弹开（开关仍闭合）"
            0x02 -> "未接锁或断线"
            0x03 -> "线圈过载或短路"
            else -> "未知状态 $status"
        }
    }

    // ═════════════════════════════════════════════════════════
    //  组合开锁 90H
    // ═════════════════════════════════════════════════════════

    /** 组合开锁 90H */
    @Request(command = 0x90)
    data class ComboOpen(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val bitmap24_17: UByte,
        @Field(order = 2) val bitmap16_9: UByte,
        @Field(order = 3) val bitmap8_1: UByte,
    ) : McuCommand, McuMessage
}
