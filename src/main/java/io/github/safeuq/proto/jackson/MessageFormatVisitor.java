// Copyright (c) 2022 - Safeuq Mohamed, mohamedsafeuq@outlook.com
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     https://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package io.github.safeuq.proto.jackson;

import com.fasterxml.jackson.core.JsonParser.NumberType;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.jsonFormatVisitors.JsonArrayFormatVisitor;
import com.fasterxml.jackson.databind.jsonFormatVisitors.JsonFormatVisitorWrapper;
import com.fasterxml.jackson.databind.jsonFormatVisitors.JsonIntegerFormatVisitor;
import com.fasterxml.jackson.databind.jsonFormatVisitors.JsonMapFormatVisitor;
import com.fasterxml.jackson.databind.jsonFormatVisitors.JsonNumberFormatVisitor;
import com.fasterxml.jackson.databind.jsonFormatVisitors.JsonObjectFormatVisitor;
import com.fasterxml.jackson.databind.jsonFormatVisitors.JsonStringFormatVisitor;
import com.fasterxml.jackson.databind.type.TypeFactory;
import com.google.protobuf.Any;
import com.google.protobuf.BoolValue;
import com.google.protobuf.BytesValue;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.EnumValueDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.DoubleValue;
import com.google.protobuf.Duration;
import com.google.protobuf.FieldMask;
import com.google.protobuf.FloatValue;
import com.google.protobuf.Int32Value;
import com.google.protobuf.Int64Value;
import com.google.protobuf.ListValue;
import com.google.protobuf.Message;
import com.google.protobuf.NullValue;
import com.google.protobuf.StringValue;
import com.google.protobuf.Struct;
import com.google.protobuf.Timestamp;
import com.google.protobuf.UInt32Value;
import com.google.protobuf.UInt64Value;
import com.google.protobuf.Value;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Describes a generated message to a {@link JsonFormatVisitorWrapper} (the hook schema generators
 * such as jackson-module-jsonSchema use) in the shape {@link JacksonFormat} actually writes: proto
 * field names, 64-bit integers as strings, enums as their names, well-known types in their JSON
 * form.
 */
final class MessageFormatVisitor {
  private static final Set<String> STRING_MESSAGES =
      fullNames(Timestamp.getDescriptor(), Duration.getDescriptor(), FieldMask.getDescriptor());
  private static final Set<String> WRAPPER_MESSAGES =
      fullNames(
          BoolValue.getDescriptor(),
          Int32Value.getDescriptor(),
          UInt32Value.getDescriptor(),
          Int64Value.getDescriptor(),
          UInt64Value.getDescriptor(),
          StringValue.getDescriptor(),
          BytesValue.getDescriptor(),
          FloatValue.getDescriptor(),
          DoubleValue.getDescriptor());
  // Struct holds arbitrary keys and Any holds "@type" plus the packed message's fields, so both are
  // described as objects without declared properties.
  private static final Set<String> OPEN_OBJECT_MESSAGES =
      fullNames(Struct.getDescriptor(), Any.getDescriptor());

  private final boolean preservingProtoFieldNames;

  MessageFormatVisitor(final boolean preservingProtoFieldNames) {
    this.preservingProtoFieldNames = preservingProtoFieldNames;
  }

  void visitMessage(
      final Message defaultInstance,
      final JsonFormatVisitorWrapper visitor,
      final JavaType typeHint)
      throws JsonMappingException {
    final Descriptor descriptor = defaultInstance.getDescriptorForType();
    final String fullName = descriptor.getFullName();
    if (STRING_MESSAGES.contains(fullName)) {
      visitor.expectStringFormat(typeHint);
      return;
    }
    if (WRAPPER_MESSAGES.contains(fullName)) {
      visitValue(descriptor.findFieldByName("value"), defaultInstance, visitor, typeHint);
      return;
    }
    if (fullName.equals(Value.getDescriptor().getFullName())) {
      visitor.expectAnyFormat(typeHint);
      return;
    }
    if (fullName.equals(ListValue.getDescriptor().getFullName())) {
      visitor.expectArrayFormat(typeHint);
      return;
    }
    final JsonObjectFormatVisitor objectVisitor = visitor.expectObjectFormat(typeHint);
    if (objectVisitor == null || OPEN_OBJECT_MESSAGES.contains(fullName)) {
      return;
    }
    for (final FieldDescriptor field : descriptor.getFields()) {
      objectVisitor.optionalProperty(
          MessageFields.propertyName(field, preservingProtoFieldNames),
          (fieldVisitor, fieldType) -> visitField(field, defaultInstance, fieldVisitor, fieldType),
          fieldType(field, defaultInstance));
    }
  }

  private void visitField(
      final FieldDescriptor field,
      final Message owner,
      final JsonFormatVisitorWrapper visitor,
      final JavaType typeHint)
      throws JsonMappingException {
    if (field.isMapField()) {
      final JsonMapFormatVisitor mapVisitor = visitor.expectMapFormat(typeHint);
      if (mapVisitor == null) {
        return;
      }
      final Message entry = messageDefaultInstance(owner, field);
      final FieldDescriptor valueField = field.getMessageType().findFieldByName("value");
      // Map keys are always JSON strings, whatever their proto type.
      mapVisitor.keyFormat(
          (keyVisitor, keyType) -> keyVisitor.expectStringFormat(keyType),
          TypeFactory.defaultInstance().constructType(String.class));
      mapVisitor.valueFormat(
          (valueVisitor, valueType) -> visitValue(valueField, entry, valueVisitor, valueType),
          valueType(valueField, entry));
    } else if (field.isRepeated()) {
      final JsonArrayFormatVisitor arrayVisitor = visitor.expectArrayFormat(typeHint);
      if (arrayVisitor == null) {
        return;
      }
      arrayVisitor.itemsFormat(
          (itemVisitor, itemType) -> visitValue(field, owner, itemVisitor, itemType),
          valueType(field, owner));
    } else {
      visitValue(field, owner, visitor, typeHint);
    }
  }

  /** Describes one value of the field, i.e. an element if the field is repeated. */
  private void visitValue(
      final FieldDescriptor field,
      final Message owner,
      final JsonFormatVisitorWrapper visitor,
      final JavaType typeHint)
      throws JsonMappingException {
    switch (field.getType()) {
      case INT32:
      case SINT32:
      case SFIXED32:
        visitInteger(visitor, typeHint, NumberType.INT);
        break;
      case UINT32:
      case FIXED32:
        visitInteger(visitor, typeHint, NumberType.LONG);
        break;
      case FLOAT:
        visitNumber(visitor, typeHint, NumberType.FLOAT);
        break;
      case DOUBLE:
        visitNumber(visitor, typeHint, NumberType.DOUBLE);
        break;
      case BOOL:
        visitor.expectBooleanFormat(typeHint);
        break;
      case INT64:
      case SINT64:
      case SFIXED64:
      case UINT64:
      case FIXED64:
      case STRING:
      case BYTES:
        visitor.expectStringFormat(typeHint);
        break;
      case ENUM:
        visitEnum(field, visitor, typeHint);
        break;
      case MESSAGE:
      case GROUP:
        visitMessage(messageDefaultInstance(owner, field), visitor, typeHint);
        break;
    }
  }

  private static void visitInteger(
      final JsonFormatVisitorWrapper visitor, final JavaType typeHint, final NumberType numberType)
      throws JsonMappingException {
    final JsonIntegerFormatVisitor integerVisitor = visitor.expectIntegerFormat(typeHint);
    if (integerVisitor != null) {
      integerVisitor.numberType(numberType);
    }
  }

  private static void visitNumber(
      final JsonFormatVisitorWrapper visitor, final JavaType typeHint, final NumberType numberType)
      throws JsonMappingException {
    final JsonNumberFormatVisitor numberVisitor = visitor.expectNumberFormat(typeHint);
    if (numberVisitor != null) {
      numberVisitor.numberType(numberType);
    }
  }

  private static void visitEnum(
      final FieldDescriptor field, final JsonFormatVisitorWrapper visitor, final JavaType typeHint)
      throws JsonMappingException {
    if (field.getEnumType().getFullName().equals(NullValue.getDescriptor().getFullName())) {
      // JacksonFormat writes google.protobuf.NullValue as a JSON null.
      visitor.expectNullFormat(typeHint);
      return;
    }
    final JsonStringFormatVisitor stringVisitor = visitor.expectStringFormat(typeHint);
    if (stringVisitor == null) {
      return;
    }
    final Set<String> valueNames = new LinkedHashSet<>();
    for (final EnumValueDescriptor value : field.getEnumType().getValues()) {
      valueNames.add(value.getName());
    }
    stringVisitor.enumTypes(valueNames);
  }

  /** The Java type hint for the whole field: a List for repeated fields, a Map for map fields. */
  private static JavaType fieldType(final FieldDescriptor field, final Message owner) {
    final TypeFactory typeFactory = TypeFactory.defaultInstance();
    if (field.isMapField()) {
      final Message entry = messageDefaultInstance(owner, field);
      final FieldDescriptor valueField = field.getMessageType().findFieldByName("value");
      return typeFactory.constructMapType(
          Map.class, typeFactory.constructType(String.class), valueType(valueField, entry));
    }
    if (field.isRepeated()) {
      return typeFactory.constructCollectionType(List.class, valueType(field, owner));
    }
    return valueType(field, owner);
  }

  /** The Java type matching the JSON form of one value, e.g. String for int64 fields. */
  private static JavaType valueType(final FieldDescriptor field, final Message owner) {
    final Class<?> valueClass;
    switch (field.getType()) {
      case INT32:
      case SINT32:
      case SFIXED32:
        valueClass = Integer.class;
        break;
      case UINT32:
      case FIXED32:
        valueClass = Long.class;
        break;
      case FLOAT:
        valueClass = Float.class;
        break;
      case DOUBLE:
        valueClass = Double.class;
        break;
      case BOOL:
        valueClass = Boolean.class;
        break;
      case MESSAGE:
      case GROUP:
        valueClass = messageDefaultInstance(owner, field).getClass();
        break;
      default:
        valueClass = String.class;
        break;
    }
    return TypeFactory.defaultInstance().constructType(valueClass);
  }

  /** Default instance of a message-typed field; for a map field this is its map entry message. */
  private static Message messageDefaultInstance(final Message owner, final FieldDescriptor field) {
    return owner.newBuilderForType().newBuilderForField(field).getDefaultInstanceForType();
  }

  private static Set<String> fullNames(final Descriptor... descriptors) {
    final Set<String> fullNames = new HashSet<>();
    for (final Descriptor descriptor : descriptors) {
      fullNames.add(descriptor.getFullName());
    }
    return fullNames;
  }
}
