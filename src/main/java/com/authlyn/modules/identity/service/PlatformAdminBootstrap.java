package com.authlyn.modules.identity.service;

import java.util.Arrays;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Promotes the users in {@code authlyn.admin.bootstrap-emails} at startup. */
@Component
public class PlatformAdminBootstrap implements ApplicationRunner {

    private final PlatformRoleService platformRoleService;
    private final String bootstrapEmails;

    public PlatformAdminBootstrap(PlatformRoleService platformRoleService,
                                  @Value("${authlyn.admin.bootstrap-emails:}") String bootstrapEmails) {
        this.platformRoleService = platformRoleService;
        this.bootstrapEmails = bootstrapEmails;
    }

    @Override
    public void run(ApplicationArguments args) {
        platformRoleService.bootstrapAdmins(Arrays.stream(bootstrapEmails.split(","))
                .filter(email -> !email.isBlank())
                .toList());
    }
}
