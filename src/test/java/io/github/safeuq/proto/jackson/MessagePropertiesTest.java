package io.github.safeuq.proto.jackson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.module.jsonSchema.JsonSchemaGenerator;
import com.google.protobuf.Int64Value;
import com.google.protobuf.ProtocolStringList;
import io.github.safeuq.proto.entities.Name;
import io.github.safeuq.proto.entities.Person;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

public class MessagePropertiesTest {
  private static List<String> beanProperties(final ObjectMapper mapper, final Class<?> type) {
    return mapper
        .getSerializationConfig()
        .introspect(mapper.constructType(type))
        .findProperties()
        .stream()
        .map(BeanPropertyDefinition::getName)
        .sorted()
        .collect(Collectors.toList());
  }

  private static JsonNode schema(final ObjectMapper mapper, final Class<?> type) throws Exception {
    return mapper.valueToTree(new JsonSchemaGenerator(mapper).generateSchema(type));
  }

  @Test
  public void testBeanPropertiesAreProtoFields() {
    final JsonMapper mapper = JsonMapper.builder().addModule(new JavaProtoModule()).build();

    assertEquals(
        Arrays.asList(
            "address2line",
            "age",
            "aliases",
            "avatar",
            "balance",
            "createdAt",
            "history",
            "id",
            "name",
            "status",
            "tags"),
        beanProperties(mapper, Person.class));
  }

  @Test
  public void testBeanPropertiesPreservingProtoFieldNames() {
    final JsonMapper mapper =
        JsonMapper.builder()
            .addModule(JavaProtoModule.builder().preservingProtoFieldNames().build())
            .build();

    assertEquals(
        Arrays.asList(
            "address_2line",
            "age",
            "aliases",
            "avatar",
            "balance",
            "created_at",
            "history",
            "id",
            "name",
            "status",
            "tags"),
        beanProperties(mapper, Person.class));
  }

  @Test
  public void testJsonSchemaMatchesProtoJson() throws Exception {
    final JsonMapper mapper = JsonMapper.builder().addModule(new JavaProtoModule()).build();
    final JsonNode properties = schema(mapper, Person.class).get("properties");

    assertEquals(
        Arrays.asList(
            "name",
            "tags",
            "id",
            "status",
            "createdAt",
            "aliases",
            "age",
            "balance",
            "avatar",
            "history",
            "address2line"),
        fieldNames(properties));
    assertEquals("object", properties.at("/name/type").asText());
    assertEquals("string", properties.at("/name/properties/firstName/type").asText());
    assertEquals("array", properties.at("/tags/type").asText());
    assertEquals("string", properties.at("/tags/items/type").asText());
    assertEquals("string", properties.at("/id/type").asText());
    assertEquals("string", properties.at("/status/type").asText());
    assertEquals("[\"STATUS_UNSPECIFIED\",\"ACTIVE\"]", properties.at("/status/enum").toString());
    assertEquals("string", properties.at("/createdAt/type").asText());
    assertEquals("object", properties.at("/aliases/type").asText());
    // Name was already described under "name", so the map value refers back to it.
    assertEquals(
        "urn:jsonschema:io:github:safeuq:proto:entities:Name",
        properties.at("/aliases/additionalProperties/$ref").asText());
    assertEquals("integer", properties.at("/age/type").asText());
    assertEquals("string", properties.at("/balance/type").asText());
    assertEquals("string", properties.at("/avatar/type").asText());
    assertEquals("array", properties.at("/history/type").asText());
    assertEquals("string", properties.at("/history/items/type").asText());
  }

  @Test
  public void testJsonSchemaPreservingProtoFieldNames() throws Exception {
    final JsonMapper mapper =
        JsonMapper.builder()
            .addModule(JavaProtoModule.builder().preservingProtoFieldNames().build())
            .build();
    final JsonNode properties = schema(mapper, Person.class).get("properties");

    assertEquals("string", properties.at("/created_at/type").asText());
    assertEquals("string", properties.at("/name/properties/first_name/type").asText());
  }

  private static List<String> fieldNames(final JsonNode node) {
    final List<String> names = new ArrayList<>();
    node.fieldNames().forEachRemaining(names::add);
    return names;
  }

  @Test
  public void testWrapperPropertyFlattensToItsValue() {
    final JsonMapper mapper = JsonMapper.builder().addModule(new JavaProtoModule()).build();
    // What swagger-core does: take the property's getter type, then look for a @JsonValue accessor.
    final BeanPropertyDefinition balance =
        mapper
            .getSerializationConfig()
            .introspect(mapper.constructType(Person.class))
            .findProperties()
            .stream()
            .filter(property -> property.getName().equals("balance"))
            .findFirst()
            .orElseThrow(AssertionError::new);
    final BeanDescription balanceDescription =
        mapper.getSerializationConfig().introspect(balance.getPrimaryType());
    final AnnotatedMember valueAccessor = balanceDescription.findJsonValueAccessor();

    assertEquals(Int64Value.class, balance.getRawPrimaryType());
    assertEquals("getValue", valueAccessor.getName());
    assertEquals(long.class, valueAccessor.getRawType());
    assertNull(
        mapper
            .getSerializationConfig()
            .introspect(mapper.constructType(Name.class))
            .findJsonValueAccessor());
  }

  @Test
  public void testWrapperSerializationUnchanged() throws Exception {
    final JsonMapper mapper = JsonMapper.builder().addModule(new JavaProtoModule()).build();
    final Person person = Person.newBuilder().setBalance(Int64Value.of(5)).build();

    final String json = mapper.writeValueAsString(person);

    assertEquals("{\"balance\":\"5\"}", json);
    assertEquals(person, mapper.readValue(json, Person.class));
    assertEquals("\"5\"", mapper.writeValueAsString(Int64Value.of(5)));
  }

  public static class PlainTags {
    public ProtocolStringList tags;
  }

  private static BeanPropertyDefinition property(
      final BeanDescription description, final String name) {
    return description.findProperties().stream()
        .filter(property -> property.getName().equals(name))
        .findFirst()
        .orElseThrow(AssertionError::new);
  }

  @Test
  public void testRepeatedStringPropertyIsList() {
    final JsonMapper mapper = JsonMapper.builder().addModule(new JavaProtoModule()).build();
    final JavaType stringList =
        mapper.getTypeFactory().constructCollectionType(List.class, String.class);

    for (final ObjectMapper introspecting : Arrays.asList(mapper, mapper.copy())) {
      final BeanPropertyDefinition forSerialization =
          property(
              introspecting.getSerializationConfig().introspect(mapper.constructType(Person.class)),
              "tags");
      final BeanPropertyDefinition forDeserialization =
          property(
              introspecting
                  .getDeserializationConfig()
                  .introspect(mapper.constructType(Person.class)),
              "tags");

      assertEquals(stringList, forSerialization.getPrimaryType());
      assertEquals(stringList, forSerialization.getPrimaryMember().getType());
      assertEquals("getTagsList", forSerialization.getGetter().getName());
      assertEquals(stringList, forDeserialization.getPrimaryType());
    }
  }

  @Test
  public void testProtocolStringListOutsideMessagesUnchanged() {
    final JsonMapper mapper = JsonMapper.builder().addModule(new JavaProtoModule()).build();

    assertEquals(
        ProtocolStringList.class,
        property(
                mapper.getSerializationConfig().introspect(mapper.constructType(PlainTags.class)),
                "tags")
            .getRawPrimaryType());
    assertEquals(
        ProtocolStringList.class, mapper.constructType(ProtocolStringList.class).getRawClass());
  }

  @Test
  public void testRepeatedStringRoundTrip() throws Exception {
    final JsonMapper mapper = JsonMapper.builder().addModule(new JavaProtoModule()).build();
    final Person person = Person.newBuilder().addTags("a").addTags("b").build();

    final String json = mapper.writeValueAsString(person);

    assertEquals("{\"tags\":[\"a\",\"b\"]}", json);
    assertEquals(person, mapper.readValue(json, Person.class));
  }
}
