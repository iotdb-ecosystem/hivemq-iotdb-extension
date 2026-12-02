# HiveMQ IoTDB Storage Extension

This extension writes inbound MQTT publishes to IoTDB using the REST API v2. It stores the topic and the Base64-encoded original payload as separate `TEXT` measurements, batches writes through a bounded queue, and drains the queue during shutdown.

## Build and test

The project requires JDK 11 or later and Maven.

```sh
mvn test
mvn package
```

The package command creates `target/hivemq-iotdb-extension-0.1.0-bundle.zip`.

## Configuration

Edit `iotdb.xml` in the extension directory before deployment. Set the REST endpoint, credentials, Tree-model database and device paths, timestamp precision, queue capacity, batch size, and request timeouts. The configured device must be below the database path. Credentials in the sample file are for local development only.

IoTDB must have its REST service enabled. The extension creates the configured database and both measurements when it starts. If schema initialization fails, extension startup is prevented.

## Deploy

Extract the generated bundle into the broker's `extensions` directory. Update the extracted `iotdb.xml` with the deployment settings, then restart or reload the extension. MQTT publishes are acknowledged asynchronously after being accepted by the bounded queue; when the queue is full past the configured offer timeout, the publish is not enqueued.

## Tests

The unit suite runs the writer against a local HTTP test server. It verifies schema initialization, authenticated batched writes, binary payload preservation, monotonic timestamps, and invalid-path rejection without requiring an IoTDB instance.
