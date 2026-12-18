package ee.microstack.access.application;

import ee.microstack.access.model.UserRole;

public record AdminUser(String subject, String username, UserRole role) {}
