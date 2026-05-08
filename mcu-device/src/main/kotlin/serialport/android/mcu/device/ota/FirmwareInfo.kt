package serialport.android.mcu.device.ota

/**
 * 固件信息（待升级的固件数据）。
 *
 * @param data        固件完整二进制
 * @param version     版本号（可选）
 * @param md5         MD5 校验（可选）
 * @param packetSize  每个数据包的最大字节数（不含协议开销）
 */
data class FirmwareInfo(
    val data: ByteArray,
    val version: String? = null,
    val md5: String? = null,
    val packetSize: Int = 256,
) {
    /** 分包数。 */
    val totalPackets: Int get() = (data.size + packetSize - 1) / packetSize

    /** 获取第 [index] 个数据包（从 0 开始）。 */
    fun getPacket(index: Int): ByteArray {
        val start = index * packetSize
        val end = minOf(start + packetSize, data.size)
        return data.copyOfRange(start, end)
    }

    /** 固件总大小。 */
    val size: Int get() = data.size

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FirmwareInfo) return false
        return data.contentEquals(other.data) && version == other.version && md5 == other.md5 && packetSize == other.packetSize
    }

    override fun hashCode(): Int {
        var result = data.contentHashCode()
        result = 31 * result + (version?.hashCode() ?: 0)
        result = 31 * result + (md5?.hashCode() ?: 0)
        result = 31 * result + packetSize
        return result
    }
}
