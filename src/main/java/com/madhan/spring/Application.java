package com.madhan.spring;

import com.madhan.spring.controller.HomeController;
import org.springframework.context.ApplicationContext; // ✅ Correct one
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class Application {

	public static void main(String[] args) {

		ApplicationContext app = SpringApplication.run(Application.class, args);
		HomeController obj = app.getBean(HomeController.class);
	}

}
