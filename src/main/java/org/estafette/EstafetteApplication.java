package org.estafette;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class EstafetteApplication {

	public static void main(String[] args) {
		SpringApplication.run(EstafetteApplication.class, args);
	}

}
