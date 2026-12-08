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

import com.google.protobuf.BoolValue;
import com.google.protobuf.BytesValue;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.DoubleValue;
import com.google.protobuf.FloatValue;
import com.google.protobuf.Int32Value;
import com.google.protobuf.Int64Value;
import com.google.protobuf.Internal;
import com.google.protobuf.Message;
import com.google.protobuf.StringValue;
import com.google.protobuf.UInt32Value;
import com.google.protobuf.UInt64Value;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Looks up the proto fields behind a protoc-generated message class. */
final class MessageFields {
  private static final Set<String> WRAPPER_TYPES = new HashSet<>();

  static {
    for (final Descriptor wrapper :
        new Descriptor[] {
          BoolValue.getDescriptor(),
          Int32Value.getDescriptor(),
          UInt32Value.getDescriptor(),
          Int64Value.getDescriptor(),
          UInt64Value.getDescriptor(),
          StringValue.getDescriptor(),
          BytesValue.getDescriptor(),
          FloatValue.getDescriptor(),
          DoubleValue.getDescriptor()
        }) {
      WRAPPER_TYPES.add(wrapper.getFullName());
    }
  }

  private MessageFields() {}

  /**
   * Whether the message is a wrapper type (e.g. {@code google.protobuf.Int64Value}), which {@link
   * JacksonFormat} writes as its bare {@code value} field.
   */
  static boolean isWrapper(final Descriptor descriptor) {
    return WRAPPER_TYPES.contains(descriptor.getFullName());
  }

  /**
   * Returns the default instance of a protoc-generated message class, or {@code null} for any other
   * class (interfaces, abstract bases such as {@code GeneratedMessage}, {@code DynamicMessage}).
   */
  static @Nullable Message defaultInstanceOf(final Class<?> type) {
    if (!Message.class.isAssignableFrom(type) || Modifier.isAbstract(type.getModifiers())) {
      return null;
    }
    final Method getDefaultInstance;
    try {
      getDefaultInstance = type.getMethod("getDefaultInstance");
    } catch (NoSuchMethodException notGenerated) {
      return null;
    }
    if (!Modifier.isStatic(getDefaultInstance.getModifiers())) {
      return null;
    }
    return Internal.getDefaultInstance(type.asSubclass(Message.class));
  }

  /** The JSON property name {@link JacksonFormat} writes for the field. */
  static String propertyName(final FieldDescriptor field, final boolean preservingProtoFieldNames) {
    return preservingProtoFieldNames ? field.getName() : field.getJsonName();
  }

  /** Returns the field whose generated getter is {@code methodName}, or {@code null} if none. */
  static @Nullable FieldDescriptor fieldForGetter(
      final Descriptor descriptor, final String methodName) {
    for (final FieldDescriptor field : descriptor.getFields()) {
      if (getterName(field).equals(methodName)) {
        return field;
      }
    }
    return null;
  }

  /**
   * The getter protoc generates for the field: {@code getFoo}, {@code getFooList} for repeated
   * fields, {@code getFooMap} for map fields.
   *
   * <p>shortcut: ignores protoc's renaming of fields that clash with built-in getters (e.g. a field
   * named {@code class} becomes {@code getClass_}) and the type-name rule for proto2 groups; such
   * fields are hidden. Read the accessor names from the generated FieldAccessorTable if those come
   * up.
   */
  static String getterName(final FieldDescriptor field) {
    final StringBuilder getterName = new StringBuilder("get");
    // Same rule as protoc's UnderscoresToCamelCase: capitalise the first letter and any letter that
    // follows an underscore or a digit, drop the underscores.
    boolean capitalizeNext = true;
    for (final char character : field.getName().toCharArray()) {
      if (character >= 'a' && character <= 'z') {
        getterName.append(capitalizeNext ? Character.toUpperCase(character) : character);
        capitalizeNext = false;
      } else if (character >= 'A' && character <= 'Z') {
        getterName.append(character);
        capitalizeNext = false;
      } else if (character >= '0' && character <= '9') {
        getterName.append(character);
        capitalizeNext = true;
      } else {
        capitalizeNext = true;
      }
    }
    if (field.isMapField()) {
      getterName.append("Map");
    } else if (field.isRepeated()) {
      getterName.append("List");
    }
    return getterName.toString();
  }
}
