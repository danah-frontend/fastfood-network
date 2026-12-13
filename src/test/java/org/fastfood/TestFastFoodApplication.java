package org.fastfood;

import org.springframework.boot.SpringApplication;

public class TestFastFoodApplication {

	public static void main(String[] args) {
		SpringApplication.from(FastFoodApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
