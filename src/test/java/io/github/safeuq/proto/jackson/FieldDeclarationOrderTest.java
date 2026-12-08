package io.github.safeuq.proto.jackson;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.google.protobuf.DescriptorProtos.DescriptorProto;
import com.google.protobuf.DescriptorProtos.FieldDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FileDescriptor;
import com.google.protobuf.DynamicMessage;
import com.google.protobuf.MessageOrBuilder;
import io.github.safeuq.proto.entities.Shuffled;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;

public class FieldDeclarationOrderTest {
  private static final Shuffled SHUFFLED =
      Shuffled.newBuilder().setThird("3").setFirst("1").setSecond("2").build();

  private static String print(
      final JacksonFormat.PrinterBuilder printerBuilder, final MessageOrBuilder message)
      throws Exception {
    final StringWriter output = new StringWriter();
    try (JsonGenerator generator = new JsonMapper().createGenerator(output)) {
      printerBuilder.build().appendTo(message, generator);
    }
    return output.toString();
  }

  @Test
  public void testDefaultIsFieldNumberOrder() throws Exception {
    final JsonMapper mapper = JsonMapper.builder().addModule(new JavaProtoModule()).build();

    assertEquals(
        "{\"first\":\"1\",\"second\":\"2\",\"third\":\"3\"}", mapper.writeValueAsString(SHUFFLED));
  }

  @Test
  public void testModuleOption() throws Exception {
    final JsonMapper mapper =
        JsonMapper.builder()
            .addModule(JavaProtoModule.builder().preservingFieldDeclarationOrder().build())
            .build();

    final String json = mapper.writeValueAsString(SHUFFLED);

    assertEquals("{\"third\":\"3\",\"first\":\"1\",\"second\":\"2\"}", json);
    assertEquals(SHUFFLED, mapper.readValue(json, Shuffled.class));
  }

  @Test
  public void testWithDefaultValueFields() throws Exception {
    final Shuffled withoutFirst = Shuffled.newBuilder().setThird("3").setSecond("2").build();

    assertEquals(
        "{\"third\":\"3\",\"first\":\"\",\"second\":\"2\"}",
        print(
            JacksonFormat.printerBuilder()
                .includingDefaultValueFields()
                .preservingFieldDeclarationOrder(),
            withoutFirst));
  }

  private static FieldDescriptorProto stringField(final String name, final int number) {
    return FieldDescriptorProto.newBuilder()
        .setName(name)
        .setNumber(number)
        .setLabel(FieldDescriptorProto.Label.LABEL_OPTIONAL)
        .setType(FieldDescriptorProto.Type.TYPE_STRING)
        .build();
  }

  @Test
  public void testExtensionsFollowRegularFields() throws Exception {
    // Built at runtime: protoc 3.18.1's proto2 extension gencode doesn't compile against the 4.x
    // runtime. The extension "extra" has index 0 in the file scope, the same as "second".
    final FileDescriptor file =
        FileDescriptor.buildFrom(
            FileDescriptorProto.newBuilder()
                .setName("extensions_test.proto")
                .setPackage("test")
                .setSyntax("proto2")
                .addMessageType(
                    DescriptorProto.newBuilder()
                        .setName("ShuffledExtendable")
                        .addField(stringField("second", 2))
                        .addField(stringField("first", 1))
                        .addExtensionRange(
                            DescriptorProto.ExtensionRange.newBuilder().setStart(100).setEnd(200)))
                .addExtension(
                    stringField("extra", 100).toBuilder().setExtendee(".test.ShuffledExtendable"))
                .build(),
            new FileDescriptor[0]);
    final Descriptor type = file.findMessageTypeByName("ShuffledExtendable");
    final FieldDescriptor extra = file.findExtensionByName("extra");
    final DynamicMessage message =
        DynamicMessage.newBuilder(type)
            .setField(type.findFieldByName("first"), "1")
            .setField(type.findFieldByName("second"), "2")
            .setField(extra, "x")
            .build();

    assertEquals(0, extra.getIndex());
    assertEquals(0, type.findFieldByName("second").getIndex());
    assertEquals(
        "{\"second\":\"2\",\"first\":\"1\",\"extra\":\"x\"}",
        print(JacksonFormat.printerBuilder().preservingFieldDeclarationOrder(), message));
  }
}
