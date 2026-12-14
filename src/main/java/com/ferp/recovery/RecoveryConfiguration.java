package com.ferp.recovery;

import com.ferp.backend.config.PasswordConfig;
import com.ferp.backend.entity.User;
import com.ferp.backend.repository.UserRepository;

import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EnableAutoConfiguration
@EntityScan(basePackageClasses = User.class)
@EnableJpaRepositories(basePackageClasses = UserRepository.class)
@Import({
        PasswordConfig.class,
        AdminRecoveryService.class
})
public class RecoveryConfiguration {
}