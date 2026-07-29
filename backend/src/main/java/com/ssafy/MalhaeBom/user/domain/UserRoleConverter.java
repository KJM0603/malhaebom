package com.ssafy.MalhaeBom.user.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class UserRoleConverter implements AttributeConverter<UserRole, String> {

  @Override
  public String convertToDatabaseColumn(UserRole role) {
    return role == null ? null : role.name();
  }

  @Override
  public UserRole convertToEntityAttribute(String value) {
    return value == null ? null : UserRole.valueOf(value);
  }
}
