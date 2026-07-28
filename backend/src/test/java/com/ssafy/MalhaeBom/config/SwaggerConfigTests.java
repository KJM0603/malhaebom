package com.ssafy.MalhaeBom.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.Test;

class SwaggerConfigTests {

    @Test
    void configuresDummyUserHeaderApiKey() {
        OpenAPI openAPI = new SwaggerConfig().openAPI();
        SecurityScheme securityScheme = openAPI.getComponents()
                .getSecuritySchemes()
                .get("dummyUser");

        assertNotNull(securityScheme);
        assertEquals(SecurityScheme.Type.APIKEY, securityScheme.getType());
        assertEquals(SecurityScheme.In.HEADER, securityScheme.getIn());
        assertEquals("X-Dummy-User-Id", securityScheme.getName());
    }
}
