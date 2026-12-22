package com.praxis.lab.sources;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sources")
public class SourceController {

	private final SourceRepository repository;

	public SourceController(SourceRepository repository) {
		this.repository = repository;
	}

	@GetMapping
	public List<Source> list() {
		return repository.findAll();
	}

	@GetMapping("/expired")
	public List<Source> expired() {
		return repository.findExpired();
	}

}
