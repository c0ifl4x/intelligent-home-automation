package pl.miloszgilga.iha.relay.server.mqtt

internal enum class MqttTestInboundTopic(override val path: String) : MqttInboundTopic {
  SIMPLE_TEST_TOPIC("ids/test/simple-topic"),
  ;
}
