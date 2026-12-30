package com.platform.uop.config;

import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.node.JsonNodeType;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.util.JsonFormat;
import com.platform.uop.proto.v1.ConfigurationEntry;
import com.platform.uop.proto.v1.ConfigurationValue;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.AbstractJacksonHttpMessageConverter;

import java.lang.reflect.Field;

/**
 * Registers protobuf JSON (de)serialization for {@link ConfigurationEntry} on the
 * {@link ObjectMapper} used by Spring MVC's {@link AbstractJacksonHttpMessageConverter}s, so
 * the {@code PATCH /descriptor} endpoint can bind {@link ConfigurationEntry} lists from and to
 * JSON using {@link JsonFormat} (proto3 JSON mapping, e.g. {@code stringValue}).
 * <p>
 * Serialization uses {@link JsonFormat#printer()} and writes raw JSON, avoiding Jackson's
 * default bean introspection of protobuf internals (e.g. {@code allFields},
 * {@code defaultInstanceForType}) which would otherwise create reference cycles.
 * <p>
 * Because this project uses the {@code tools.jackson} Jackson distribution and Spring Boot 4.x
 * does not expose a customizable {@code ObjectMapper} bean for the web converter, the mapper is
 * swapped on the converter via reflection on its {@code defaultMapper} field.
 */
@Configuration
public class JacksonProtobufConfig {

  @Bean
  public BeanPostProcessor protobufConverterCustomizer() {
    return new BeanPostProcessor() {
      @SuppressWarnings("unchecked")
      @Override
      public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof AbstractJacksonHttpMessageConverter<?> converter) {
          try {
            ObjectMapper current = converter.getMapper();
            System.out.println("[PROTOBUF] Patching Jackson converter '" + beanName + "' mapper=" + current);
            SimpleModule proto = new SimpleModule("protobuf");
            proto.addSerializer(ConfigurationEntry.class, new ConfigurationEntrySerializer());
            proto.addDeserializer(ConfigurationEntry.class, new ConfigurationEntryDeserializer());
            ObjectMapper updated = current.rebuild().addModule(proto).build();
            Field field = AbstractJacksonHttpMessageConverter.class.getDeclaredField("defaultMapper");
            field.setAccessible(true);
            field.set(converter, updated);
            System.out.println("[PROTOBUF] Patched converter '" + beanName + "' defaultMapper -> " + updated);
          } catch (Exception e) {
            System.out.println("[PROTOBUF] Failed to patch converter '" + beanName + "': " + e);
            throw new IllegalStateException("Failed to register protobuf module on Jackson converter", e);
          }
        }
        return bean;
      }
    };
  }

  static class ConfigurationEntrySerializer extends ValueSerializer<ConfigurationEntry> {
    @Override
    public void serialize(ConfigurationEntry value, JsonGenerator gen, SerializationContext ctxt)
        throws JacksonException {
      try {
        gen.writeRawValue(JsonFormat.printer().print(value));
      } catch (InvalidProtocolBufferException e) {
        throw new IllegalStateException("Failed to serialize configuration entry", e);
      }
    }
  }

  static class ConfigurationEntryDeserializer extends ValueDeserializer<ConfigurationEntry> {
    @Override
    public ConfigurationEntry deserialize(JsonParser p, DeserializationContext ctxt)
        throws JacksonException {
      JsonNode node = (JsonNode) p.readValueAsTree();
      ConfigurationEntry.Builder builder = ConfigurationEntry.newBuilder();
      JsonNode keyNode = node.get("key");
      if (keyNode != null && keyNode.getNodeType() != JsonNodeType.MISSING) {
        builder.setKey(keyNode.asText());
      }
      JsonNode valueNode = node.get("value");
      if (valueNode != null && valueNode.getNodeType() == JsonNodeType.OBJECT) {
        for (String field : valueNode.propertyNames()) {
          JsonNode fv = valueNode.get(field);
          ConfigurationValue.Builder v = ConfigurationValue.newBuilder();
          switch (field) {
            case "stringValue":
              v.setStringValue(fv.asText());
              break;
            case "intValue":
            case "uintValue":
              v.setIntValue(fv.asLong());
              break;
            case "doubleValue":
              v.setDoubleValue(fv.asDouble());
              break;
            case "boolValue":
              v.setBoolValue(fv.asBoolean());
              break;
            default:
              v.setStringValue(fv.asText());
              break;
          }
          builder.setValue(v.build());
          break;
        }
      }
      return builder.build();
    }
  }
}
