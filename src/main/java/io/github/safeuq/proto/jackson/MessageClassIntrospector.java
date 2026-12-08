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

import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.PropertyName;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.cfg.MapperConfig;
import com.fasterxml.jackson.databind.introspect.AnnotatedMethod;
import com.fasterxml.jackson.databind.introspect.BasicBeanDescription;
import com.fasterxml.jackson.databind.introspect.BasicClassIntrospector;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import com.fasterxml.jackson.databind.introspect.ClassIntrospector;
import com.fasterxml.jackson.databind.introspect.POJOPropertyBuilder;
import com.fasterxml.jackson.databind.introspect.TypeResolutionContext;
import com.google.protobuf.ProtocolStringList;
import java.util.List;

/**
 * Reports {@code repeated string} properties of generated messages as {@code List<String>} instead
 * of protoc's {@code ProtocolStringList}, both from {@link BeanPropertyDefinition#getPrimaryType()}
 * and from the property's getter. Jackson can't instantiate {@code ProtocolStringList}, so tools
 * that build values from bean properties fail on it.
 *
 * <p>Only bean descriptions of generated messages change; {@code ProtocolStringList} used anywhere
 * else keeps its type. Jackson keeps a single class introspector per mapper, so registering this
 * replaces any other module's.
 */
class MessageClassIntrospector extends BasicClassIntrospector {
  private static final long serialVersionUID = 1L;

  @Override
  public BasicBeanDescription forSerialization(
      final SerializationConfig config, final JavaType type, final MixInResolver mixInResolver) {
    return retypeStringLists(config, true, super.forSerialization(config, type, mixInResolver));
  }

  @Override
  public BasicBeanDescription forDeserialization(
      final DeserializationConfig config, final JavaType type, final MixInResolver mixInResolver) {
    return retypeStringLists(config, false, super.forDeserialization(config, type, mixInResolver));
  }

  @Override
  public ClassIntrospector copy() {
    // BasicClassIntrospector.copy() would return the base class, and mapper.copy() would lose this.
    return new MessageClassIntrospector();
  }

  private static BasicBeanDescription retypeStringLists(
      final MapperConfig<?> config,
      final boolean forSerialization,
      final BasicBeanDescription description) {
    if (MessageFields.defaultInstanceOf(description.getBeanClass()) == null) {
      return description;
    }
    final List<BeanPropertyDefinition> properties = description.findProperties();
    for (int index = 0; index < properties.size(); index++) {
      final BeanPropertyDefinition property = properties.get(index);
      final AnnotatedMethod getter = property.getGetter();
      if (getter != null && getter.getRawType() == ProtocolStringList.class) {
        properties.set(index, new StringListProperty(config, forSerialization, property, getter));
      }
    }
    return description;
  }

  /** The same property, built around a copy of its getter that resolves to {@code List<String>}. */
  private static final class StringListProperty extends POJOPropertyBuilder {
    private static final long serialVersionUID = 1L;

    StringListProperty(
        final MapperConfig<?> config,
        final boolean forSerialization,
        final BeanPropertyDefinition source,
        final AnnotatedMethod getter) {
      super(
          config,
          config.getAnnotationIntrospector(),
          forSerialization,
          PropertyName.construct(source.getInternalName()),
          source.getFullName());
      final TypeResolutionContext getterTypes = getter.getTypeContext();
      final TypeResolutionContext stringListTypes =
          reflectedType -> {
            final JavaType resolved = getterTypes.resolveType(reflectedType);
            return resolved.getRawClass() == ProtocolStringList.class
                ? config.getTypeFactory().constructCollectionType(List.class, String.class)
                : resolved;
          };
      addGetter(
          new AnnotatedMethod(
              stringListTypes, getter.getAnnotated(), getter.getAllAnnotations(), null),
          source.getFullName(),
          source.isExplicitlyNamed(),
          true,
          false);
    }
  }
}
