package mcu.device.annotation

import mcu.annotation.*

/**
 * 36路锁控板协议（注解版）。
 *
 * 与 WT24 类似但支持 36 路锁（3 字节 → 5 字节位图）。
 *
 * 帧格式（不定长，XOR 校验）：
 * ```
 * CMD(1) ADDR(1) [LOCK#/DATA...] [FIXED/FEATURE](1) XOR(1)
 * ```
 * - CMD: 80=读, 8A=开, 90=组合开
 * - ADDR: 01~0F
 * - LOCK#: 01~24（00=全部）
 * - 校验: XOR
 *
 * 全部读取回复 (80H)：CMD ADDR B36-33 B32-25 B24-17 B16-9 B8-1 FEATURE XOR
 * 组合开锁 (90H)：CMD ADDR B8-1 B16-9 B24-17 B32-25 B36-33 FIXED(11) XOR
 */
@McuProtocol(
    header = [],
    length = LengthField(size = 0),
    checksum = ChecksumField(type = ChecksumType.XOR, target = ChecksumTarget.ALL),
)
sealed interface Lock36Protocol {

    // ═════════════════════════════════════════════════════════
    //  状态查询 80H
    // ═════════════════════════════════════════════════════════

    @Request(command = 0x80)
    data class ReadLock(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val lockIndex: UByte,
    ) : McuCommand, McuMessage

    @Request(command = 0x80)
    data class ReadAll(@Field(order = 0) val addr: UByte) : McuCommand, McuMessage

    @Response(command = 0x80)
    data class SingleLockStatus(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val lockIndex: UByte,
        @Field(order = 2) val status: UByte,
    ) : McuMessage

    @Response(command = 0x80)
    data class AllStatusReport(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val bitmap36_33: UByte,
        @Field(order = 2) val bitmap32_25: UByte,
        @Field(order = 3) val bitmap24_17: UByte,
        @Field(order = 4) val bitmap16_9: UByte,
        @Field(order = 5) val bitmap8_1: UByte,
        @Field(order = 6) val feature: UByte,
    ) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  开锁 8AH
    // ═════════════════════════════════════════════════════════

    @Request(command = 0x8A)
    data class OpenLock(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val lockIndex: UByte,
    ) : McuCommand, McuMessage

    @Request(command = 0x8A)
    data class OpenAll(@Field(order = 0) val addr: UByte) : McuCommand, McuMessage

    @Response(command = 0x8A)
    data class OpenLockResult(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val lockIndex: UByte,
        @Field(order = 2) val status: UByte,
    ) : McuMessage

    // ═════════════════════════════════════════════════════════
    //  组合开锁 90H
    // ═════════════════════════════════════════════════════════

    @Request(command = 0x90)
    data class ComboOpen(
        @Field(order = 0) val addr: UByte,
        @Field(order = 1) val bitmap8_1: UByte,
        @Field(order = 2) val bitmap16_9: UByte,
        @Field(order = 3) val bitmap24_17: UByte,
        @Field(order = 4) val bitmap32_25: UByte,
        @Field(order = 5) val bitmap36_33: UByte,
    ) : McuCommand, McuMessage
}
