# HiveMQ IoTDB Storage Extension

[English](README.md) | 中文

根据数据模型选择 REST API 端点，存储收到的 MQTT 发布消息。

[![CI](https://github.com/iotdb-ecosystem/hivemq-iotdb-extension/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/iotdb-ecosystem/hivemq-iotdb-extension/actions/workflows/ci.yml)

## 功能说明

- 拦截每次 `onPublish`，把 topic 和 Base64 编码的原始负载存成两个 `TEXT` 测点，并把记录放入有界队列。
- Tree 模式在累积到 `batchSize` 条记录或 `batchFlushIntervalMillis` 毫秒后，将这一批 POST 到 `/rest/v2/insertRecords`。
- Table 模式将 topic 存为标签、Base64 负载存为字段，并通过 `/rest/table/v1/nonQuery` 发送转义后的 SQL。
- 启动时按所选模型创建数据库和 schema；初始化失败会阻止扩展启动。
- 扩展关闭时排空队列；在 `queueOfferTimeoutMillis` 内无法入队的发布会被丢弃，不会写入。

## 兼容性

| 服务端版本 | 数据模型 | 协议 | JDK |
|---|---|---|---|
| 2.x | Tree 和 Table | Tree 使用 HTTP REST v2；Table 使用 Table REST v1 | Java 11 及以上 |

- HiveMQ 扩展 SDK 4.4.0（`provided`）、Apache HttpClient 4.5、fastjson 以及用于解析 `iotdb.xml` 的 dom4j。
- 设备路径必须位于数据库路径之下，否则扩展会拒绝启动。

## 构建

前置条件：JDK 11 及以上、Maven 3.8 及以上。CI 使用 Temurin 11 构建。

```sh
git clone https://github.com/iotdb-ecosystem/hivemq-iotdb-extension.git
cd hivemq-iotdb-extension
mvn -B -ntp verify
```

构建产出扩展包 `target/hivemq-iotdb-extension-0.1.0-bundle.zip`，其中包含 `hivemq-extension.xml`、`iotdb.xml` 以及 `lib/` 下的 shaded jar。

## 测试

```sh
mvn -B -ntp verify
```

5 个单元测试让写入器针对本地 HTTP 测试服务器运行：schema 初始化、带认证的写入并保持二进制负载、单调递增时间戳、SQL 转义及非法标识符拒绝。不需要 broker 或后端实例，这正是 CI 执行的命令。

## 配置

| `iotdb.xml` 配置项 | 默认值 | 含义 |
|---|---|---|
| `url` | `http://127.0.0.1:18080` | IoTDB REST 基础 URL |
| `username`、`password` | `root`、`root` | Basic 认证凭据 |
| `database` | `root.hivemq` | Tree 模型数据库路径 |
| `device` | `root.hivemq.mqtt_client` | 设备路径，必须位于 `database` 之下 |
| `timestampPrecision` | `ms` | 必须与服务端设置一致：`ms`、`us` 或 `ns` |
| `topicMeasurement` | `mqtt_topic` | 保存 topic 的测点 |
| `payloadMeasurement` | `payload_base64` | 保存 Base64 负载的测点 |
| `model` | `tree` | 选择 `tree` 或 `table` 存储模式 |
| `table` | `mqtt_messages` | `model` 为 `table` 时的目标表 |
| `batchSize` | `100` | 每次 `insertRecords` 请求的记录数 |
| `batchFlushIntervalMillis` | `10` | 最大批量等待时间 |
| `queueCapacity` | `10000` | 有界队列容量 |
| `queueOfferTimeoutMillis` | `100` | 入队超时，超过即丢弃该发布 |
| `requestTimeoutMillis` | `5000` | HTTP 请求超时 |

```xml
<iotdb>
    <url>http://127.0.0.1:18080</url>
    <username>root</username>
    <password>change-me</password>
    <database>root.hivemq</database>
    <device>root.hivemq.mqtt_client</device>
    <model>tree</model>
    <table>mqtt_messages</table>
    <timestampPrecision>ms</timestampPrecision>
    <batchSize>100</batchSize>
    <batchFlushIntervalMillis>10</batchFlushIntervalMillis>
</iotdb>
```

使用 Table 模式时，将 `<model>` 设为 `table`，数据库使用简单名称（如
`telemetry`），并在 `<table>` 中填写目标表；`device` 仅用于 Tree 模式。

## 使用

```sh
unzip target/hivemq-iotdb-extension-0.1.0-bundle.zip -d /opt/hivemq/extensions
# 编辑 /opt/hivemq/extensions/hivemq-iotdb-extension-0.1.0/iotdb.xml
# 然后重启或重新加载 broker
```

发布消息在队列接受后异步确认。

## 项目状态

上游候选项目。计划进入 HiveMQ 社区扩展目录；该目录的维护者欢迎接收本代码——请提交 issue，我们会转移代码或共同维护。

## 许可证

Apache-2.0，详见 [LICENSE](LICENSE)。

