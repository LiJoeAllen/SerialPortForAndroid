#ifndef MY_APPLICATION_SERIALPORT_H
#define MY_APPLICATION_SERIALPORT_H

// 串口参数结构体声明
struct SerialConfig {
    unsigned int baudrate;
    int data_bits;
    int stop_bits;
    int parity;
    int flow_control;
    unsigned char vmin;
    int vtime;
};

#endif //MY_APPLICATION_SERIALPORT_H
