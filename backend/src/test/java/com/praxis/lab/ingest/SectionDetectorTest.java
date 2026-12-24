package com.praxis.lab.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class SectionDetectorTest {

	private static List<String> run(String docType, String... paragraphs) {
		SectionDetector d = new SectionDetector(docType);
		List<String> labels = new ArrayList<>();
		for (String p : paragraphs) {
			d.accept(p);
			labels.add(d.current());
		}
		return labels;
	}

	@Test
	void tenKHeadingsInVariousFormats() {
		List<String> labels = run("10-K",
				"UNITED STATES SECURITIES AND EXCHANGE COMMISSION",
				"Item 1. Business",
				"The Company designs smartphones.",
				"ITEM 1A. RISK FACTORS",
				"Item 1A of this report is referenced elsewhere; see Item 7 for more.",
				"Item 1B — Unresolved Staff Comments",
				"Item 2 Properties",
				"Item 3. Legal Proceedings",
				"Item 7. Management’s Discussion and Analysis of Financial Condition and Results of Operations",
				"Item 7A. Quantitative and Qualitative Disclosures About Market Risk",
				"Item 8. Financial Statements and Supplementary Data",
				"Item 8 of Part II contains the statements.");
		assertThat(labels).containsExactly(
				SectionDetector.COVER,
				"Item 1 Business", "Item 1 Business",
				"Item 1A Risk Factors", "Item 1A Risk Factors",
				"Item 1B Unresolved Staff Comments",
				"Item 2 Properties",
				"Item 3 Legal Proceedings",
				"Item 7 MD&A",
				"Item 7A Market Risk Disclosures",
				"Item 8 Financial Statements", "Item 8 Financial Statements");
	}

	@Test
	void tenQTracksPartsAndRunningHeaders() {
		List<String> labels = run("10-Q",
				"PART I. FINANCIAL INFORMATION",
				"ITEM 1. FINANCIAL STATEMENTS",
				"PART I",                 // running page header
				"Item 1",                 // running page header
				"Item 2. Management's Discussion and Analysis",
				"PART II. OTHER INFORMATION",
				"Item 1. Legal Proceedings",
				"Item 1A. Risk Factors",
				"Item 6. Exhibits");
		assertThat(labels).containsExactly(
				SectionDetector.COVER,
				"Part I Item 1 Financial Statements",
				"Part I Item 1 Financial Statements",
				"Part I Item 1 Financial Statements",
				"Part I Item 2 MD&A",
				"Part I Item 2 MD&A",
				"Part II Item 1 Legal Proceedings",
				"Part II Item 1A Risk Factors",
				"Part II Item 6 Exhibits");
	}

	@Test
	void riskFactorsInTenQWithoutPartHeadingIsPartII() {
		assertThat(run("10-Q", "Item 1A. Risk Factors")).containsExactly("Part II Item 1A Risk Factors");
	}

	@Test
	void annualReportContentAfterItem15IsLabeledByItsOwnHeadings() {
		List<String> labels = run("10-K",
				"Item 8. Financial Statements and Supplementary Data.",
				"The Consolidated Financial Statements appear on pages 170-320.",
				"Item 15. Exhibits, Financial Statement Schedules.",
				"Management’s discussion and analysis",
				"Revenue increased.",
				"Consolidated Financial Statements");
		assertThat(labels).containsExactly(
				"Item 8 Financial Statements", "Item 8 Financial Statements",
				"Item 15 Exhibits",
				"Item 7 MD&A" + SectionDetector.CROSS_REF, "Item 7 MD&A" + SectionDetector.CROSS_REF,
				"Item 8 Financial Statements" + SectionDetector.CROSS_REF);
	}

	@Test
	void tenQWithCrossReferenceIndexIsLabeledByOwnHeadings() {
		List<String> labels = run("10-Q",
				"Consolidated financial highlights (unaudited)",
				"Net revenue rose.",
				"Consolidated statements of income (unaudited)",
				"Part II – Other information",
				"Item 1A. Risk Factors.");
		assertThat(labels).containsExactly(
				"Part I Item 2 MD&A" + SectionDetector.CROSS_REF, "Part I Item 2 MD&A" + SectionDetector.CROSS_REF,
				"Part I Item 1 Financial Statements" + SectionDetector.CROSS_REF,
				"Part I Item 1 Financial Statements" + SectionDetector.CROSS_REF,
				"Part II Item 1A Risk Factors");
	}

	@Test
	void mdaHeadingBeforeItem15IsNotRelabeled() {
		assertThat(run("10-K", "Item 7. MD&A", "Management’s discussion and analysis"))
			.containsExactly("Item 7 MD&A", "Item 7 MD&A");
	}


	@Test
	void tracksCurrentNoteAndResetsItOnSectionChange() {
		SectionDetector d = new SectionDetector("10-K");
		d.accept("Item 8. Financial Statements and Supplementary Data");
		assertThat(d.currentNote()).isNull();
		d.accept("Note 14 – Segment Information and Geographic Data");
		assertThat(d.currentNote()).isEqualTo("Note 14 Segment Information and Geographic Data");
		for (int i = 0; i < 10; i++) {
			d.accept("The Company manages its business primarily on a geographic basis, paragraph " + i + ".");
		}
		d.accept("Note 2 to the Consolidated Financial Statements describes revenue."); // cross-reference
		assertThat(d.currentNote()).isEqualTo("Note 14 Segment Information and Geographic Data");
		d.accept("NOTE 5 — DERIVATIVES");
		assertThat(d.currentNote()).isEqualTo("Note 5 Derivatives");
		d.accept("Item 9A. Controls and Procedures");
		assertThat(d.current()).isEqualTo("Item 9A Controls and Procedures");
		assertThat(d.currentNote()).isNull();
	}


	@Test
	void noteNumberAndTitleOnSeparateLines() {
		SectionDetector d = new SectionDetector("10-K");
		d.accept("Item 8. Financial Statements and Supplementary Data");
		d.accept("NOTE 2");
		d.accept("SEGMENT INFORMATION");
		assertThat(d.currentNote()).isEqualTo("Note 2 Segment Information");
		d.accept("Under U.S. GAAP, our operating segments are aggregated into five reportable segments.");
		assertThat(d.currentNote()).isEqualTo("Note 2 Segment Information");
		d.accept("NOTE 3");
		d.accept("The following table presents supplemental information about our balance sheet accounts.");
		assertThat(d.currentNote()).isEqualTo("Note 3"); // long sentence is not a title
	}


	@Test
	void numberedNoteHeadingsOnlyInFinancialStatementsAndInOrder() {
		SectionDetector d = new SectionDetector("10-Q");
		d.accept("Item 2. Management's Discussion and Analysis");
		d.accept("1. Net sales increased");
		assertThat(d.currentNote()).isNull(); // not in financial statements
		d.accept("PART I. FINANCIAL INFORMATION");
		d.accept("Item 1. Financial Statements");
		d.accept("1. Basis of Presentation");
		assertThat(d.currentNote()).isEqualTo("Note 1 Basis of Presentation");
		d.accept("3. Goodwill and Intangible Assets");
		assertThat(d.currentNote()).isEqualTo("Note 1 Basis of Presentation"); // out of order: a list item
		d.accept("2. Segment Information");
		assertThat(d.currentNote()).isEqualTo("Note 2 Segment Information");
	}

}
