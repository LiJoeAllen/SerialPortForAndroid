# MCU Protocol Python Tools

协议开发辅助工具集。

## frame_tool.py

帧分析、校验计算、模板生成。

```bash
# 分析帧结构
python frame_tool.py analyze "5A A5 06 02 01 25 01 00 FA A3 4B" \
    --header-size 2 --length-size 1 --prefix-size 2

# 计算 CRC16
python frame_tool.py crc16 "01 03 00 00 00 0A"

# 计算 XOR 校验
python frame_tool.py xor "80 01 03"

# 生成 Kotlin 注解协议模板
python frame_tool.py template --name FreezerV101 --header "5A A5" --prefix "02 01"

# 对比两组 HEX 数据
python frame_tool.py compare "AA 55 03 01 00 FA" "AA 55 03 01 00 FB"
```

## 支持的校验算法

| 命令 | 算法 | 使用场景 |
|------|------|---------|
| `crc16` | CRC-16/MODBUS | ModBus, FreezerV101, JY-M401, M109E |
| `crc8` | CRC-8 | 1-Wire, Dallas 传感器 |
| `xor` | XOR 异或和 | WT24, 36路锁控板 |
| `sum` | SUM 累加和 | 简单校验 |
| `sum-inv` | (~sum)+1 补码 | 净水机协议 |
