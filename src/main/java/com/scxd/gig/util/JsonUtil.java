package com.scxd.gig.util;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.scxd.gig.exception.ServiceException;

import java.io.IOException;

public class JsonUtil {

    private JsonUtil() {}

    public static final ObjectMapper SERIALIZER = new ObjectMapper();
    public static final ObjectWriter PRETTY_JSON_WRITER = SERIALIZER.writerWithDefaultPrettyPrinter();

    static {
        SERIALIZER.configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false);
        SERIALIZER.configure(SerializationFeature.FAIL_ON_UNWRAPPED_TYPE_IDENTIFIERS, false);
        SERIALIZER.configure(SerializationFeature.CLOSE_CLOSEABLE, true);
        SERIALIZER.configure(SerializationFeature.WRITE_ENUMS_USING_TO_STRING, true);
        SERIALIZER.configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, true);
        SERIALIZER.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        SERIALIZER.configure(DeserializationFeature.FAIL_ON_IGNORED_PROPERTIES, false);
        SERIALIZER.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        SERIALIZER.configure(DeserializationFeature.USE_JAVA_ARRAY_FOR_JSON_ARRAY, true);
        SERIALIZER.configure(DeserializationFeature.READ_ENUMS_USING_TO_STRING, true);

        SERIALIZER.registerModule(new JavaTimeModule());
    }


    public static String readStringValue(String source, String path) throws IOException {
        JsonNode root = SERIALIZER.readTree(source);
        JsonNode node = root.at(path);
        return node.textValue();
    }

    public static <T> T readTypeAt(String source, String path, TypeReference<T> typeReference) throws IOException {
        JsonNode root = SERIALIZER.readTree(source);
        return SERIALIZER.readValue(root.at(path).traverse(), typeReference);
    }

    public static <T> T readType(String source, TypeReference<T> typeReference) throws IOException {
        return SERIALIZER.readValue(source, typeReference);
    }

    public static <T> T readType(String source) throws IOException {
        return SERIALIZER.readValue(source, new TypeReference<T>() {});
    }

    public static <T> T readType(String source, Class<T> type) throws JsonProcessingException {
        return SERIALIZER.readValue(source, type);
    }

    public static <T> T readType(JsonParser source, Class<T> type) throws IOException {
        return SERIALIZER.readValue(source, type);
    }

    public static <T> T readType(JsonNode source, Class<T> type) throws IOException {
        return SERIALIZER.readValue(source.traverse(), type);
    }

    public static JsonNode readTree(String content) throws IOException {
        return SERIALIZER.readTree(content);
    }

    public static String writeAsString(Object content){
        try {
            return SERIALIZER.writeValueAsString(content);
        } catch (JsonProcessingException e) {
            throw new ServiceException("无法序列化此参数:{}" + e);
        }
    }

    public static String writeAsPrettyString(Object content) throws JsonProcessingException {
        return PRETTY_JSON_WRITER.writeValueAsString(content);
    }

    public static boolean isJson(String content) {
        try {
            SERIALIZER.readTree(content);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
