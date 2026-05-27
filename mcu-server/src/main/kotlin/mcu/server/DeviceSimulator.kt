package mcu.server


interface DeviceSimulator {
    
    suspend fun register(server: TcpDeviceServer<*>)
}
