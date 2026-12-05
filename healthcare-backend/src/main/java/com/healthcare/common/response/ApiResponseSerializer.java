package com.healthcare.common.response;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;

/**
 * Success envelopes always carry {@code data} (possibly null, e.g. "no active SOS");
 * error envelopes never do. Timestamps are ISO-8601 instants.
 */
@SuppressWarnings("rawtypes")
public class ApiResponseSerializer extends StdSerializer<ApiResponse> {

    public ApiResponseSerializer() {
        super(ApiResponse.class);
    }

    @Override
    public void serialize(ApiResponse value, JsonGenerator gen, SerializerProvider provider) throws IOException {
        gen.writeStartObject();
        gen.writeBooleanField("success", value.isSuccess());
        if (value.isSuccess()) {
            gen.writeFieldName("data");
            provider.defaultSerializeValue(value.getData(), gen);
            if (value.getMessage() != null) {
                gen.writeStringField("message", value.getMessage());
            }
        } else {
            gen.writeFieldName("error");
            provider.defaultSerializeValue(value.getError(), gen);
        }
        gen.writeFieldName("timestamp");
        provider.defaultSerializeValue(value.getTimestamp(), gen);
        gen.writeEndObject();
    }
}
