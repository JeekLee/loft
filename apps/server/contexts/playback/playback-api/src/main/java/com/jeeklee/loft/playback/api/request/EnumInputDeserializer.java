package com.jeeklee.loft.playback.api.request;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import java.io.IOException;

/** Retains enum integer-token coercion without exposing domain types to request binding. */
public final class EnumInputDeserializer extends StdDeserializer<String> {
    public EnumInputDeserializer() {
        super(String.class);
    }

    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        // EnumDeserializer reads integer tokens as ints: -0 is ordinal zero and overflow is a binding error.
        // Quoted text must retain its spelling: the former enum binding rejects the string "-0".
        if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
            return Integer.toString(parser.getIntValue());
        }
        return StringDeserializer.instance.deserialize(parser, context);
    }
}
