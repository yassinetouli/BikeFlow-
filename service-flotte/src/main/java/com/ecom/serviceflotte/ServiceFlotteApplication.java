
package com.ecom.serviceflotte;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
@SpringBootApplication
@EnableFeignClients
public class ServiceFlotteApplication {

    public static void main(String[] args) {
        SpringApplication.run(ServiceFlotteApplication.class, args);
    }
}
