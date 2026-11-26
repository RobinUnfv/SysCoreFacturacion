package pe.syscore.facturacion;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** SysCoreFacturacion v2: envio de comprobantes electronicos a SUNAT. */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class SysCoreFacturacionApplication {

    public static void main(String[] args) {
        SpringApplication.run(SysCoreFacturacionApplication.class, args);
    }
}
