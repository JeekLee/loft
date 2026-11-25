package com.jeeklee.loft.moderation.api.config;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import java.io.IOException;

/** Preserve enum JSON integer binding (including numeric -0) while the application receives a raw String. */
public class EnumOrdinalStringDeserializer extends JsonDeserializer<String> {
    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) return Integer.toString(parser.getIntValue());
        return StringDeserializer.instance.deserialize(parser, context);
    }
}
