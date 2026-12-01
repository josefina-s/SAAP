package com.saap.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Activa los procesos programados (@Scheduled), como el agente de seguimiento (CU-06).
@Configuration
@EnableScheduling
public class ProgramacionConfig {
}
