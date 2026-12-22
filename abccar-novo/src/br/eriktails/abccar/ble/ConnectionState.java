package br.eriktails.abccar.ble;

/**
 * Estados possíveis da conexão BLE com o módulo do carro.
 */
public enum ConnectionState {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    DISCOVERING,
    READY,
    BLUETOOTH_OFF,
    ERROR
}
