package com.internhiring.backend.config;

import com.internhiring.backend.dto.RegisterRequest;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserService userService;
    private final UserRepository userRepository;

    @Value("${admin.email}")
    private String adminEmail;

    @Value("${admin.password}")
    private String adminPassword;

    @Override
    public void run(String... args) throws Exception {
        // Thay đổi: Kiểm tra chính xác email admin từ .env đã tồn tại chưa
        if (!userRepository.existsByEmail(adminEmail)) {
            RegisterRequest admin = new RegisterRequest();
            admin.setEmail(adminEmail);
            admin.setPassword(adminPassword);
            admin.setFirstName("System");
            admin.setLastName("Admin");
            admin.setPhoneNumber("0123456789");

            userService.createUser(admin, Role.ADMIN);
            System.out.println(">>> Admin account created/verified from .env: " + adminEmail);
        } else {
            System.out.println(">>> Admin account already exists: " + adminEmail);
        }
    }
}
