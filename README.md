# HiveMQ IoTDB Storage Extension

English | [中文](README_ZH.md)

Stores inbound MQTT publishes through the REST API endpoint selected by the data model.

[![CI](https://github.com/iotdb-ecosystem/hivemq-iotdb-extension/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/iotdb-ecosystem/hivemq-iotdb-extension/actions/workflows/ci.yml)

## What it does

- Intercepts every `onPublish`, stores the topic and the Base64-encoded original payload as two `TEXT` measurements and queues the record in a bounded queue.
- In Tree mode, batches up to `batchSize` records or `batchFlushIntervalMillis` worth of records and posts them to `/rest/v2/insertRecords`.
- In Table mode, stores the topic as a tag and the Base64 payload as a field using escaped SQL through `/rest/table/v1/nonQuery`.
- Creates the configured database and schema at startup; a failed schema initialization stops the extension from starting.
- Drains the queue during extension shutdown; a publish that cannot be enqueued within `queueOfferTimeoutMillis` is dropped and never stored.

## Compatibility

| Server version | Data model | Protocol | JDK |
|---|---|---|---|
| 2.x | Tree and Table | HTTP REST v2 for Tree; Table REST v1 for Table | Java 11 or newer |

- HiveMQ extension SDK 4.4.0 (`provided`), Apache HttpClient 4.5, fastjson and dom4j for `iotdb.xml`.
- The device path must be below the database path; the extension refuses to start otherwise.

## Build

Prerequisites: a JDK 11 or newer and Maven 3.8 or newer. CI builds with Temurin 11.

```sh
git clone https://github.com/iotdb-ecosystem/hivemq-iotdb-extension.git
cd hivemq-iotdb-extension
mvn -B -ntp verify
```

The build produces the extension bundle `target/hivemq-iotdb-extension-0.1.0-bundle.zip` containing `hivemq-extension.xml`, `iotdb.xml` and the shaded jar under `lib/`.

## Test

```sh
mvn -B -ntp verify
```

Five unit tests run the writer against a local HTTP test server: schema initialization, authenticated writes with binary payload preservation, monotonic timestamps, SQL escaping and rejection of invalid identifiers. No broker or backend instance is needed, and this is exactly the command CI runs.

## Configuration

| Key in `iotdb.xml` | Default | Meaning |
|---|---|---|
| `url` | `http://127.0.0.1:18080` | IoTDB REST base URL |
| `username`, `password` | `root`, `root` | Basic-auth credentials |
| `database` | `root.hivemq` | Tree-model database path |
| `device` | `root.hivemq.mqtt_client` | Device path, must stay below `database` |
| `timestampPrecision` | `ms` | Must match the server setting: `ms`, `us` or `ns` |
| `topicMeasurement` | `mqtt_topic` | Measurement holding the topic |
| `payloadMeasurement` | `payload_base64` | Measurement holding the Base64 payload |
| `model` | `tree` | Selects `tree` or `table` storage |
| `table` | `mqtt_messages` | Target table when `model` is `table` |
| `batchSize` | `100` | Records per `insertRecords` request |
| `batchFlushIntervalMillis` | `10` | Maximum batching delay |
| `queueCapacity` | `10000` | Bounded queue capacity |
| `queueOfferTimeoutMillis` | `100` | Enqueue timeout before a publish is dropped |
| `requestTimeoutMillis` | `5000` | HTTP request timeout |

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

For Table mode, set `<model>table</model>`, use a simple database name such as
`telemetry`, and set `<table>` to the destination table. The `device` setting
is only used in Tree mode.

## Usage

```sh
unzip target/hivemq-iotdb-extension-0.1.0-bundle.zip -d /opt/hivemq/extensions
# edit /opt/hivemq/extensions/hivemq-iotdb-extension-0.1.0/iotdb.xml
# then restart or reload the broker
```

Publishes are acknowledged asynchronously once the queue has accepted them.

## Project status

Upstream candidate. Intended for the HiveMQ community extensions; maintainers of that catalog are welcome to adopt this code — open an issue and we will transfer or co-maintain it.

## License

Apache-2.0. See [LICENSE](LICENSE).

