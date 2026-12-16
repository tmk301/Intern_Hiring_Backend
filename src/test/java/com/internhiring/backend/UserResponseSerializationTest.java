package com.internhiring.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.dto.UserResponse;
import com.internhiring.backend.entity.Role;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserResponseSerializationTest {

    @Test
    void testSerialization() throws Exception {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

        UserResponse response = new UserResponse(
                1L,
                "test@example.com",
                "John",
                "Doe",
                "0123456789",
                "https://avatar.url",
                null,
                null,
                null,
                "blue",
                true,
                Role.CANDIDATE,
                false,
                true,
                LocalDateTime.now().plusDays(30),
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        try {
            String json = mapper.writeValueAsString(response);
            System.out.println("SERIALIZED JSON: " + json);
            assertNotNull(json);
            assertTrue(json.contains("\"isMember\":true"));
        } catch (Exception e) {
            e.printStackTrace();
            throw e;
        }
    }
}
