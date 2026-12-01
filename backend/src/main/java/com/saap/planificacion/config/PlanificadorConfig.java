package com.saap.planificacion.config;

import com.saap.planificacion.motor.ConfiguracionMotor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Pone a disposicion de Spring la configuracion del motor (saap.planificador en application.yml).
@Configuration
@EnableConfigurationProperties({PlanificadorProperties.class, ReplanificacionAutomaticaProperties.class, ProgresoProperties.class})
public class PlanificadorConfig {

    @Bean
    public ConfiguracionMotor configuracionMotor(PlanificadorProperties propiedades) {
        return propiedades.aConfiguracion();
    }
}
