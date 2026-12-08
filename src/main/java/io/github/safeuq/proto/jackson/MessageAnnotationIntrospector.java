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

import com.fasterxml.jackson.databind.PropertyName;
import com.fasterxml.jackson.databind.introspect.Annotated;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.introspect.AnnotatedMethod;
import com.fasterxml.jackson.databind.introspect.NopAnnotationIntrospector;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Message;
import org.jspecify.annotations.Nullable;

/**
 * Makes Jackson's bean introspection ({@code BeanDescription.findProperties()}) of a generated
 * message list exactly its proto fields, under the names {@link MessageSerializer} writes. Tools
 * that read bean properties instead of asking the serializer (e.g. swagger-core) rely on this.
 *
 * <p>Wrapper types (e.g. {@code Int64Value}) report {@code getValue()} as their JSON value (as if
 * annotated with {@code @JsonValue}), so tools that honour it describe a wrapper field as its bare
 * value rather than an object holding {@code value}.
 *
 * <p>Other property types stay the Java getter types, so a {@code Timestamp} field is still
 * described as an object rather than the string the serializer writes, and an {@code Int64Value} as
 * an integer rather than a string.
 */
public class MessageAnnotationIntrospector extends NopAnnotationIntrospector {
  private static final long serialVersionUID = 1L;

  private final boolean preservingProtoFieldNames;

  MessageAnnotationIntrospector(final boolean preservingProtoFieldNames) {
    this.preservingProtoFieldNames = preservingProtoFieldNames;
  }

  @Override
  public boolean hasIgnoreMarker(final AnnotatedMember member) {
    // Members inherited from GeneratedMessage and friends land here too, and are hidden.
    return Message.class.isAssignableFrom(member.getDeclaringClass()) && findField(member) == null;
  }

  @Override
  public @Nullable PropertyName findNameForSerialization(final Annotated annotated) {
    if (!(annotated instanceof AnnotatedMethod)) {
      return null;
    }
    final FieldDescriptor field = findField((AnnotatedMethod) annotated);
    return field == null
        ? null
        : PropertyName.construct(MessageFields.propertyName(field, preservingProtoFieldNames));
  }

  @Override
  public @Nullable Boolean hasAsValue(final Annotated annotated) {
    if (!(annotated instanceof AnnotatedMethod)) {
      return null;
    }
    final AnnotatedMethod method = (AnnotatedMethod) annotated;
    final Message defaultInstance = MessageFields.defaultInstanceOf(method.getDeclaringClass());
    final boolean isWrapperValue =
        defaultInstance != null
            && MessageFields.isWrapper(defaultInstance.getDescriptorForType())
            && method.getName().equals("getValue");
    return isWrapperValue ? Boolean.TRUE : null;
  }

  private static @Nullable FieldDescriptor findField(final AnnotatedMember member) {
    if (!(member instanceof AnnotatedMethod)) {
      return null;
    }
    final Message defaultInstance = MessageFields.defaultInstanceOf(member.getDeclaringClass());
    return defaultInstance == null
        ? null
        : MessageFields.fieldForGetter(defaultInstance.getDescriptorForType(), member.getName());
  }
}
