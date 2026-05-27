#!/usr/bin/env python3
"""
MCU 协议帧分析工具 —— 解析和生成二进制协议帧。

功能：
- 从 HEX 字符串解析帧结构
- 计算 CRC8 / CRC16-Modbus / CRC16-CCITT / XOR / SUM / SUM_INVERTED
- 生成注解格式的协议定义模板
- 对比两组 HEX 数据校验一致性

使用示例：
    python frame_tool.py analyze "5A A5 06 02 01 25 01 00 FA A3 4B"
    python frame_tool.py crc16 "01 03 00 00 00 0A"
    python frame_tool.py template --name FreezerV101 --header "5A A5"
"""

import sys
import re
from dataclasses import dataclass
from typing import Optional, List


# ─── 校验算法 ─────────────────────────────────────────────────

def crc8(data: bytes, poly: int = 0x31, init: int = 0xFF) -> bytes:
    table = []
    for i in range(256):
        crc = i
        for _ in range(8):
            crc = ((crc << 1) ^ poly) & 0xFF if (crc & 0x80) else (crc << 1) & 0xFF
        table.append(crc)
    crc = init
    for b in data:
        crc = table[(crc ^ b) & 0xFF] ^ ((crc << 8) & 0xFF)
    return bytes([crc & 0xFF])


def crc16_modbus(data: bytes) -> bytes:
    table = []
    for i in range(256):
        crc = i
        for _ in range(8):
            crc = ((crc >> 1) ^ 0xA001) if (crc & 0x0001) else (crc >> 1)
        table.append(crc & 0xFFFF)
    crc = 0xFFFF
    for b in data:
        crc = ((crc >> 8) ^ table[(crc ^ b) & 0xFF]) & 0xFFFF
    return bytes([crc & 0xFF, (crc >> 8) & 0xFF])


def crc16_ccitt(data: bytes) -> bytes:
    table = []
    for i in range(256):
        crc = i << 8
        for _ in range(8):
            crc = ((crc << 1) ^ 0x1021) & 0xFFFF if (crc & 0x8000) else (crc << 1) & 0xFFFF
        table.append(crc)
    crc = 0xFFFF
    for b in data:
        crc = ((crc << 8) ^ table[((crc >> 8) ^ b) & 0xFF]) & 0xFFFF
    return bytes([(crc >> 8) & 0xFF, crc & 0xFF])


def xor_checksum(data: bytes) -> bytes:
    result = 0
    for b in data:
        result ^= b
    return bytes([result & 0xFF])


def sum_checksum(data: bytes) -> bytes:
    result = sum(data) & 0xFF
    return bytes([result])


def sum_inverted(data: bytes) -> bytes:
    s = sum(data) & 0xFF
    result = ((~s) + 1) & 0xFF
    return bytes([result])


CHECKSUM_ALGOS = {
    "CRC8": crc8,
    "CRC16_MODBUS": crc16_modbus,
    "CRC16_CCITT": crc16_ccitt,
    "XOR": xor_checksum,
    "SUM": sum_checksum,
    "SUM_INVERTED": sum_inverted,
}


# ─── HEX 工具 ─────────────────────────────────────────────────

def hex_to_bytes(s: str) -> bytes:
    """将 '5A A5 06 02' 转为 b'\\x5a\\xa5\\x06\\x02'"""
    s = re.sub(r'[^0-9a-fA-F]', ' ', s).strip()
    return bytes.fromhex(s.replace(' ', ''))


def bytes_to_hex(data: bytes, sep: str = " ") -> str:
    return sep.join(f"{b:02X}" for b in data)


# ─── 帧分析 ───────────────────────────────────────────────────

@dataclass
class FrameAnalysis:
    raw: bytes
    header: bytes
    length: Optional[int]
    prefix: bytes
    command: int
    payload: bytes
    checksum: bytes
    checksum_ok: bool = True


def analyze_frame(
    hex_str: str,
    header_size: int = 0,
    length_size: int = 0,
    prefix_size: int = 0,
    checksum_size: int = 2,
    checksum_algo: str = "CRC16_MODBUS",
    command_offset: int = 0,
) -> FrameAnalysis:
    """分析帧结构并打印结果"""
    data = hex_to_bytes(hex_str)
    pos = 0

    header = data[:header_size]
    pos += header_size

    length = None
    if length_size == 1:
        length = data[pos]
        pos += 1
    elif length_size == 2:
        length = (data[pos] << 8) | data[pos + 1]
        pos += 2

    pos += command_offset

    prefix = data[pos:pos + prefix_size]
    pos += prefix_size

    cmd = data[pos]
    pos += 1

    payload_end = len(data) - checksum_size
    payload = data[pos:payload_end]
    checksum = data[payload_end:]

    # 校验
    algo_fn = CHECKSUM_ALGOS.get(checksum_algo)
    checksum_ok = True
    if algo_fn:
        if checksum_algo in ("CRC16_MODBUS", "CRC16_CCITT"):
            check_target = data[:payload_end]
        elif checksum_algo == "XOR":
            check_target = data[:payload_end]
        else:
            check_target = data[:payload_end]
        expected = algo_fn(check_target)
        checksum_ok = (checksum == expected)

    return FrameAnalysis(
        raw=data, header=header, length=length,
        prefix=prefix, command=cmd,
        payload=payload, checksum=checksum,
        checksum_ok=checksum_ok,
    )


def print_analysis(hex_str: str, **kwargs):
    """打印人类可读的帧分析结果"""
    a = analyze_frame(hex_str, **kwargs)
    print(f"═══ Frame Analysis ═══")
    print(f"Raw:     {bytes_to_hex(a.raw)}")
    print(f"Header:  {bytes_to_hex(a.header) + f' [{len(a.header)}B]' if a.header else '(none)'}")
    if a.length is not None:
        print(f"Length:  0x{a.length:02X} ({a.length})")
    if a.prefix:
        print(f"Prefix:  {bytes_to_hex(a.prefix)}")
    print(f"Command: 0x{a.command:02X} ({a.command})")
    print(f"Payload: {bytes_to_hex(a.payload)} [{len(a.payload)}B]")
    cs = bytes_to_hex(a.checksum)
    ok = "✅ OK" if a.checksum_ok else "❌ MISMATCH"
    print(f"Checksum: {cs} {ok}")
    print(f"══════════════════════")


# ─── 协议模板生成 ───────────────────────────────────────────

def generate_kotlin_template(name: str, header: str, prefix: str = "",
                              checksum_type: str = "CRC16_MODBUS",
                              checksum_target: str = "COMMAND_PAYLOAD",
                              length_size: int = 1) -> str:
    """生成 Kotlin 注解协议定义模板"""
    header_bytes = ", ".join(f"0x{b:02X}" for b in hex_to_bytes(header))
    prefix_bytes = ", ".join(f"0x{b:02X}" for b in hex_to_bytes(prefix)) if prefix else ""
    prefix_ann = f",\n    prefixBytes = [{prefix_bytes}]" if prefix_bytes else ""
    extra = 4 if prefix_bytes else 0  # rough estimate
    extra_str = f",\n    extra = {extra}" if extra else ""

    return f"""@McuProtocol(
    header = [{header_bytes}],
    length = LengthField(size = {length_size}, includesCommand = true{extra_str}),
    checksum = ChecksumField(type = ChecksumType.{checksum_type}, target = ChecksumTarget.{checksum_target}){prefix_ann},
)
sealed interface {name} {{

    // TODO: 替换为实际的命令定义
    @Request(command = 0x01)
    @Response(command = 0x81)
    data class MyCommand(
        @Field(order = 0) val value: UByte,
    ) : McuCommand, McuMessage

    @Request(command = 0x02, noResponse = true)
    data object MyAction : McuCommand

    @Event(command = 0x8A)
    data object MyEvent : McuMessage
}}
"""


# ─── CLI ──────────────────────────────────────────────────────

def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return

    cmd = sys.argv[1]

    if cmd == "analyze":
        if len(sys.argv) < 3:
            print("Usage: frame_tool.py analyze <HEX_STRING> [options]")
            return
        hex_str = sys.argv[2]
        kwargs = {}
        i = 3
        while i < len(sys.argv):
            k = sys.argv[i]
            if k == "--header-size":
                kwargs["header_size"] = int(sys.argv[i + 1])
                i += 2
            elif k == "--length-size":
                kwargs["length_size"] = int(sys.argv[i + 1])
                i += 2
            elif k == "--prefix-size":
                kwargs["prefix_size"] = int(sys.argv[i + 1])
                i += 2
            elif k == "--checksum-size":
                kwargs["checksum_size"] = int(sys.argv[i + 1])
                i += 2
            elif k == "--checksum":
                kwargs["checksum_algo"] = sys.argv[i + 1]
                i += 2
            elif k == "--cmd-offset":
                kwargs["command_offset"] = int(sys.argv[i + 1])
                i += 2
            else:
                i += 1
        print_analysis(hex_str, **kwargs)

    elif cmd == "crc16":
        if len(sys.argv) < 3:
            print("Usage: frame_tool.py crc16 <HEX_STRING>")
            return
        data = hex_to_bytes(sys.argv[2])
        result = crc16_modbus(data)
        print(f"CRC16-Modbus({bytes_to_hex(data)}) = {bytes_to_hex(result)}")

    elif cmd == "crc8":
        data = hex_to_bytes(sys.argv[2])
        result = crc8(data)
        print(f"CRC8({bytes_to_hex(data)}) = {bytes_to_hex(result)}")

    elif cmd == "xor":
        data = hex_to_bytes(sys.argv[2])
        result = xor_checksum(data)
        print(f"XOR({bytes_to_hex(data)}) = {bytes_to_hex(result)}")

    elif cmd == "sum":
        data = hex_to_bytes(sys.argv[2])
        result = sum_checksum(data)
        print(f"SUM({bytes_to_hex(data)}) = {bytes_to_hex(result)}")

    elif cmd == "sum-inv":
        data = hex_to_bytes(sys.argv[2])
        result = sum_inverted(data)
        print(f"SUM_INV({bytes_to_hex(data)}) = {bytes_to_hex(result)}")

    elif cmd == "template":
        kwargs = {"name": "MyProtocol", "header": "AA 55"}
        i = 2
        while i < len(sys.argv):
            if sys.argv[i] == "--name" and i + 1 < len(sys.argv):
                kwargs["name"] = sys.argv[i + 1]
                i += 2
            elif sys.argv[i] == "--header" and i + 1 < len(sys.argv):
                kwargs["header"] = sys.argv[i + 1]
                i += 2
            elif sys.argv[i] == "--prefix" and i + 1 < len(sys.argv):
                kwargs["prefix"] = sys.argv[i + 1]
                i += 2
            elif sys.argv[i] == "--checksum" and i + 1 < len(sys.argv):
                kwargs["checksum_type"] = sys.argv[i + 1]
                i += 2
            else:
                i += 1
        print(generate_kotlin_template(**kwargs))

    elif cmd == "compare":
        if len(sys.argv) < 4:
            print("Usage: frame_tool.py compare <HEX_A> <HEX_B>")
            return
        a = hex_to_bytes(sys.argv[2])
        b = hex_to_bytes(sys.argv[3])
        if a == b:
            print("✅ 两组数据完全相同")
        else:
            print(f"❌ 数据不同")
            print(f"A: {bytes_to_hex(a)}")
            print(f"B: {bytes_to_hex(b)}")
            for i, (va, vb) in enumerate(zip(a, b)):
                if va != vb:
                    print(f"   偏移 {i}: 0x{va:02X} ≠ 0x{vb:02X}")

    else:
        print(f"Unknown command: {cmd}")
        print(__doc__)


if __name__ == "__main__":
    main()
