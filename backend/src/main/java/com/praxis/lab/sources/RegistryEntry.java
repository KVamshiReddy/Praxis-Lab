package com.praxis.lab.sources;

import java.time.LocalDate;

/** One row of docs/source-registry.md. */
public record RegistryEntry(
		int registryNo,
		String companyOrPublisher,
		String title,
		String docType,
		String period,
		String url,
		String owner,
		String version,
		LocalDate dateAdded,
		LocalDate expiryDate,
		String license,
		String notes,
		String localFilename) {
}
