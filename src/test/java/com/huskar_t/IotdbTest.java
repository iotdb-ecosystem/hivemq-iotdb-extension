package com.huskar_t;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IotdbTest {
    @TempDir
    Path temporaryDirectory;

    private HttpServer server;
    private ExecutorService httpExecutor;
    private final List<CapturedRequest> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger responseCode = new AtomicInteger(200);
    private CountDownLatch insertRecordsLatch;

    @BeforeEach
    void startHttpServer() throws IOException {
        insertRecordsLatch = new CountDownLatch(1);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpExecutor = Executors.newCachedThreadPool();
        server.setExecutor(httpExecutor);
        server.createContext("/rest/v2/", this::captureRequest);
        server.createContext("/rest/table/v1/", this::captureRequest);
        server.start();
    }

    private void captureRequest(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
        byte[] requestBody = exchange.getRequestBody().readAllBytes();
        String path = exchange.getRequestURI().getPath();
        String body = new String(requestBody, StandardCharsets.UTF_8);
        requests.add(new CapturedRequest(path,
                exchange.getRequestHeaders().getFirst("Authorization"), body));
        String sql = JSONObject.parseObject(body).getString("sql");
        if (path.endsWith("/insertRecords") || (sql != null && sql.startsWith("INSERT INTO"))) {
            insertRecordsLatch.countDown();
        }
        byte[] responseBody = ("{\"code\":" + responseCode.get() + ",\"message\":\"test\"}")
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, responseBody.length);
        exchange.getResponseBody().write(responseBody);
        exchange.close();
    }

    @AfterEach
    void stopHttpServer() {
        if (server != null) {
            server.stop(0);
        }
        if (httpExecutor != null) {
            httpExecutor.shutdownNow();
        }
    }

    @Test
    void createsTreeSchemaAndWritesOriginalPayloadAsBase64Batch() throws Exception {
        Iotdb iotdb = new Iotdb(writeConfig("root.hivemq", 2, "ms").toFile());
        assertTrue(iotdb.connect());
        byte[] firstPayload = new byte[]{0, '\'', (byte) 0xff};
        byte[] secondPayload = "温度".getBytes(StandardCharsets.UTF_8);

        assertTrue(iotdb.saveData("factory/line-1", firstPayload));
        assertTrue(iotdb.saveData("factory/line-2", secondPayload));
        assertTrue(insertRecordsLatch.await(3, TimeUnit.SECONDS));
        iotdb.close();

        assertEquals(4, requests.size());
        assertEquals("/rest/v2/nonQuery", requests.get(0).path);
        assertTrue(JSONObject.parseObject(requests.get(0).body).getString("sql")
                .equals("CREATE DATABASE root.hivemq"));
        assertTrue(JSONObject.parseObject(requests.get(1).body).getString("sql")
                .contains("root.hivemq.mqtt_client.mqtt_topic"));
        assertTrue(JSONObject.parseObject(requests.get(2).body).getString("sql")
                .contains("root.hivemq.mqtt_client.payload_base64"));

        CapturedRequest insert = requests.get(3);
        assertEquals("/rest/v2/insertRecords", insert.path);
        assertEquals("Basic " + Base64.getEncoder().encodeToString("root:root".getBytes(StandardCharsets.UTF_8)),
                insert.authorization);
        JSONObject body = JSONObject.parseObject(insert.body);
        JSONArray timestamps = body.getJSONArray("timestamps");
        assertEquals(2, timestamps.size());
        assertNotEquals(timestamps.getLongValue(0), timestamps.getLongValue(1));
        JSONArray measurements = body.getJSONArray("measurements_list").getJSONArray(0);
        assertEquals("mqtt_topic", measurements.getString(0));
        assertEquals("payload_base64", measurements.getString(1));
        JSONArray dataTypes = body.getJSONArray("data_types_list").getJSONArray(1);
        assertEquals("TEXT", dataTypes.getString(0));
        assertEquals("TEXT", dataTypes.getString(1));
        assertEquals("factory/line-1", body.getJSONArray("values_list").getJSONArray(0).getString(0));
        assertArrayEquals(firstPayload, Base64.getDecoder().decode(
                body.getJSONArray("values_list").getJSONArray(0).getString(1)));
        assertArrayEquals(secondPayload, Base64.getDecoder().decode(
                body.getJSONArray("values_list").getJSONArray(1).getString(1)));
        assertEquals("root.hivemq.mqtt_client", body.getJSONArray("devices").getString(0));
        assertEquals("root.hivemq.mqtt_client", body.getJSONArray("devices").getString(1));
        assertTrue(!body.getBooleanValue("is_aligned"));
    }

    @Test
    void createsTableSchemaAndWritesEscapedSqlRows() throws Exception {
        Iotdb iotdb = new Iotdb(writeConfig("root.hivemq", 2, "ms", "table", "mqtt_events").toFile());
        assertTrue(iotdb.connect());
        byte[] payload = "温度".getBytes(StandardCharsets.UTF_8);

        assertTrue(iotdb.saveData("factory/o'brien\\line", payload));
        assertTrue(iotdb.saveData("factory/second", payload));
        assertTrue(insertRecordsLatch.await(3, TimeUnit.SECONDS));
        iotdb.close();

        assertEquals(4, requests.size());
        assertEquals("/rest/table/v1/nonQuery", requests.get(0).path);
        JSONObject createDatabase = JSONObject.parseObject(requests.get(0).body);
        assertEquals("CREATE DATABASE IF NOT EXISTS hivemq", createDatabase.getString("sql"));
        assertEquals("", createDatabase.getString("database"));
        JSONObject createTable = JSONObject.parseObject(requests.get(1).body);
        assertEquals("hivemq", createTable.getString("database"));
        assertEquals(
                "CREATE TABLE IF NOT EXISTS mqtt_events (mqtt_topic STRING TAG, payload_base64 STRING FIELD)",
                createTable.getString("sql"));
        assertEquals("Basic " + Base64.getEncoder().encodeToString("root:root".getBytes(StandardCharsets.UTF_8)),
                requests.get(2).authorization);
        JSONObject insert = JSONObject.parseObject(requests.get(2).body);
        assertEquals("hivemq", insert.getString("database"));
        assertTrue(insert.getString("sql")
                .contains("INSERT INTO mqtt_events (time, mqtt_topic, payload_base64) VALUES ("));
        assertTrue(insert.getString("sql").contains("factory/o\\'brien\\\\line"));
        assertTrue(insert.getString("sql").contains("'" + Base64.getEncoder().encodeToString(payload) + "')"));
        assertEquals("/rest/table/v1/nonQuery", requests.get(3).path);
    }

    @Test
    void reportsSchemaCreationFailure() throws Exception {
        responseCode.set(500);
        Iotdb iotdb = new Iotdb(writeConfig("root.hivemq", 1, "ms").toFile());
        try {
            assertTrue(!iotdb.connect());
        } finally {
            iotdb.close();
        }
        assertEquals(1, requests.size());
    }

    @Test
    void rejectsInvalidTreePathsBeforeMakingRequests() throws Exception {
        Path config = writeConfig("root.hivemq; DROP DATABASE root.x", 1, "ms");
        assertThrows(IllegalArgumentException.class, () -> new Iotdb(config.toFile()));
        assertTrue(requests.isEmpty());
    }

    @Test
    void rejectsInvalidTableIdentifiersBeforeMakingRequests() throws Exception {
        Path badDatabase = writeConfig("events; DROP DATABASE other", 1, "ms", "table", "mqtt_events");
        assertThrows(IllegalArgumentException.class, () -> new Iotdb(badDatabase.toFile()));
        Path badTable = writeConfig("events", 1, "ms", "table", "events; DROP TABLE other");
        assertThrows(IllegalArgumentException.class, () -> new Iotdb(badTable.toFile()));
        assertTrue(requests.isEmpty());
    }

    private Path writeConfig(String database, int batchSize, String precision) throws IOException {
        return writeConfig(database, batchSize, precision, "tree", "mqtt_messages");
    }

    private Path writeConfig(String database, int batchSize, String precision, String model, String table)
            throws IOException {
        String xml = "<iotdb>"
                + "<url>http://127.0.0.1:" + server.getAddress().getPort() + "/</url>"
                + "<username>root</username><password>root</password>"
                + "<model>" + model + "</model>"
                + "<database>" + database + "</database>"
                + "<device>root.hivemq.mqtt_client</device>"
                + "<table>" + table + "</table>"
                + "<batchSize>" + batchSize + "</batchSize>"
                + "<batchFlushIntervalMillis>50</batchFlushIntervalMillis>"
                + "<queueCapacity>20</queueCapacity>"
                + "<queueOfferTimeoutMillis>100</queueOfferTimeoutMillis>"
                + "<requestTimeoutMillis>500</requestTimeoutMillis>"
                + "<timestampPrecision>" + precision + "</timestampPrecision>"
                + "</iotdb>";
        Path config = temporaryDirectory.resolve("iotdb.xml");
        Files.writeString(config, xml, StandardCharsets.UTF_8);
        return config;
    }

    private static final class CapturedRequest {
        private final String path;
        private final String authorization;
        private final String body;

        private CapturedRequest(String path, String authorization, String body) {
            this.path = path;
            this.authorization = authorization;
            this.body = body;
        }
    }
}
