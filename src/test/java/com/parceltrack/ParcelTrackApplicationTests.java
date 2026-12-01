package com.parceltrack;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;

import com.parceltrack.user.UserRepository;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class ParcelTrackApplicationTests {

	@Autowired
	private UserRepository userRepository;

	@Test
	void contextLoads() {
	}

	@Test
	void demoUsersMustChangePassword() {
		assertTrue(userRepository.findByEmailIgnoreCase("admin@parceltrack.local").orElseThrow().isMustChangePassword());
		assertTrue(userRepository.findByEmailIgnoreCase("rider@parceltrack.local").orElseThrow().isMustChangePassword());
		assertTrue(userRepository.findByEmailIgnoreCase("seller@parceltrack.local").orElseThrow().isMustChangePassword());
	}

}
