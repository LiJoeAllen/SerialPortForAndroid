package cn.heavenlybook.app.transport

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import serialport.android.mcu.core.Transport
import serialport.android.mcu.device.debug.HexMonitor

class LoggingTransport(
    private val delegate: Transport,
    private val monitor: HexMonitor,
    private val scope: CoroutineScope,
) : Transport {
    override val isOpen: Boolean get() = delegate.isOpen

    override suspend fun open() {
        delegate.open()
    }

    override suspend fun close() {
        delegate.close()
    }

    override suspend fun send(data: ByteArray) {
        scope.launch { monitor.recordTx(data) }
        delegate.send(data)
    }

    override fun observe(): Flow<ByteArray> =
        delegate.observe().onEach { scope.launch { monitor.recordRx(it) } }
}
