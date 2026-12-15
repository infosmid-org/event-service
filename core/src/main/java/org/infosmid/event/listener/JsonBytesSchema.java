package org.infosmid.event.listener;

import java.nio.charset.StandardCharsets;

import org.apache.pulsar.client.api.Schema;
import org.apache.pulsar.common.schema.SchemaInfo;
import org.apache.pulsar.common.schema.SchemaType;

/** Sends bytes as they are and tells the sink that they are JSON with the given definition. */
final class JsonBytesSchema implements Schema<byte[]> {

    private final SchemaInfo info;

    JsonBytesSchema(String name, String definition) {
        this.info = SchemaInfo.builder().name(name).type(SchemaType.JSON)
                .schema(definition.getBytes(StandardCharsets.UTF_8)).build();
    }

    @Override
    public byte[] encode(byte[] message) {
        return message;
    }

    @Override
    public byte[] decode(byte[] bytes) {
        return bytes;
    }

    @Override
    public SchemaInfo getSchemaInfo() {
        return info;
    }

    @Override
    public Schema<byte[]> clone() {
        return this;
    }
}
