package com.praxis.lab.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

class HtmlExtractorTest {

	private static final String INCOME_TABLE = """
			<table>
			  <tr><td></td><td colspan="3">Three Months Ended</td><td colspan="3">Nine Months Ended</td></tr>
			  <tr><td>(Amounts in millions)</td><td colspan="3">Oct 31, 2026</td><td colspan="3">Oct 31, 2026</td></tr>
			  <tr><td>Net sales</td><td>$</td><td>180,000</td><td></td><td>$</td><td>520,500</td><td></td></tr>
			  <tr><td>Operating expenses:</td><td></td><td></td><td></td><td></td><td></td><td></td></tr>
			  <tr><td>Loss on investments</td><td></td><td>(1,234</td><td>)</td><td></td><td>12.5</td><td>%</td></tr>
			</table>
			""";

	@Test
	void tableRowsRepeatColumnHeadersAndKeepUnits() {
		Element table = Jsoup.parse(INCOME_TABLE).selectFirst("table");
		TableText.Result r = TableText.convert(table);

		assertThat(r.dataTable()).isTrue();
		assertThat(r.units()).isEqualTo("(Amounts in millions)");
		assertThat(r.rows()).containsExactly(
				"Net sales | Three Months Ended Oct 31, 2026 | $180,000\n"
						+ "Net sales | Nine Months Ended Oct 31, 2026 | $520,500",
				"Operating expenses:",
				"Loss on investments | Three Months Ended Oct 31, 2026 | (1,234)\n"
						+ "Loss on investments | Nine Months Ended Oct 31, 2026 | 12.5%");
	}

	@Test
	void layoutTablesBecomeParagraphs() {
		Element t = Jsoup.parse("<table><tr><td>Item 1A.</td><td>Risk Factors</td></tr></table>").selectFirst("table");
		TableText.Result r = TableText.convert(t);
		assertThat(r.dataTable()).isFalse();
		assertThat(r.textRows()).containsExactly("Item 1A. Risk Factors");
	}

	@Test
	void stripsHiddenXbrlAndKeepsTableHeading() {
		String html = """
				<html xmlns:ix="http://www.xbrl.org/2013/inlineXBRL"><body>
				<div style="display:none"><ix:header><ix:hidden>dei:SecretFact 12345</ix:hidden></ix:header></div>
				<ix:header>header fact</ix:header>
				<div><span>Item 7. </span><span>Management's Discussion and Analysis</span></div>
				<p style="DISPLAY: none">hidden paragraph</p>
				<div>Revenue grew <ix:nonFraction name="x">5</ix:nonFraction>% this year.</div>
				<div>CONSOLIDATED STATEMENTS OF OPERATIONS</div>
				""" + INCOME_TABLE + "</body></html>";
		List<Block> blocks = HtmlExtractor.extract(html.getBytes(StandardCharsets.UTF_8));

		String text = HtmlExtractor.visibleText(blocks);
		assertThat(text).doesNotContain("SecretFact", "header fact", "hidden paragraph");
		assertThat(blocks.get(0)).isEqualTo(new Block.Paragraph("Item 7. Management's Discussion and Analysis", null));
		assertThat(blocks.get(1)).isEqualTo(new Block.Paragraph("Revenue grew 5% this year.", null));
		Block.Table table = (Block.Table) blocks.get(3);
		assertThat(table.heading()).isEqualTo("CONSOLIDATED STATEMENTS OF OPERATIONS");
		assertThat(table.units()).isEqualTo("(Amounts in millions)");
	}


	private static Block.Table firstTable(String bodyHtml) {
		List<Block> blocks = HtmlExtractor.extract(("<html><body>" + bodyHtml + "</body></html>")
			.getBytes(StandardCharsets.UTF_8));
		return blocks.stream().filter(b -> b instanceof Block.Table).map(b -> (Block.Table) b).findFirst().orElseThrow();
	}

	@Test
	void tableHeadingSkipsPageFootersAndUsesNearestRealHeading() {
		String intro = "Segment results reflect information on the same basis we use for internal management "
				+ "reporting and performance evaluation, and do not include certain non-business unit specific costs.";
		Block.Table t = firstTable("""
				<div>SEGMENT RESULTS</div>
				<div>%s</div>
				<div>22 The Procter &amp; Gamble Company</div>
				<div>The Procter &amp; Gamble Company 23</div>
				<div>23</div>
				""".formatted(intro) + INCOME_TABLE);
		assertThat(t.heading()).isEqualTo("SEGMENT RESULTS");
		assertThat(t.units()).isEqualTo("(Amounts in millions)");
	}

	@Test
	void tableHeadingSkipsOtherFooterShapesAndRunningItemHeaders() {
		assertThat(firstTable("<div>Segment Information</div><div>Apple Inc. | 2026 Form 10-K | 38</div>"
				+ INCOME_TABLE).heading()).isEqualTo("Segment Information");
		assertThat(firstTable("<div>Credit Portfolio</div><div>JPMorgan Chase &amp; Co./2025 Form 10-K 53</div>"
				+ "<div>Item 8</div>" + INCOME_TABLE).heading()).isEqualTo("Credit Portfolio");
	}

	@Test
	void footerRepeatedOnSeveralPagesIsSkippedEvenWithoutCompanyWord() {
		Block.Table t = firstTable("<div>Acme Holdings 11</div><p>Text on page eleven.</p>"
				+ "<div>Acme Holdings 12</div><div>Revenue by Region</div><div>Acme Holdings 13</div>" + INCOME_TABLE);
		assertThat(t.heading()).isEqualTo("Revenue by Region");
	}

	@Test
	void headingsEndingInNumbersAreNotFooters() {
		Map<String, Integer> none = Map.of();
		assertThat(HtmlExtractor.isPageFooter("The Procter & Gamble Company 23", none)).isTrue();
		assertThat(HtmlExtractor.isPageFooter("Apple Inc. | Q3 2026 Form 10-Q | 7", none)).isTrue();
		assertThat(HtmlExtractor.isPageFooter("23", none)).isTrue();
		assertThat(HtmlExtractor.isPageFooter("- 23 -", none)).isTrue();
		assertThat(HtmlExtractor.isPageFooter("Three Months Ended June 30", Map.of("Three Months Ended", 5))).isFalse();
		assertThat(HtmlExtractor.isPageFooter("Note 23", none)).isFalse();
		assertThat(HtmlExtractor.isPageFooter("Basel III Tier 1", none)).isFalse();
		assertThat(HtmlExtractor.isPageFooter("Revenue by quarter, Q 3", none)).isFalse();
		assertThat(HtmlExtractor.isPageFooter("Net sales by category", none)).isFalse();
		assertThat(firstTable("<div>Note 23</div>" + INCOME_TABLE).heading()).isEqualTo("Note 23");
	}


	private static final String YEAR_TABLE = """
			<table>
			  <tr><td></td><td colspan="2">%s</td></tr>
			  <tr><td></td><td>Americas</td><td>Europe</td></tr>
			  <tr><td>Net sales</td><td>%s</td><td>%s</td></tr>
			</table>
			""";

	@Test
	void backToBackTablesInheritIntroAndUnitsFromFirstTableInRun() {
		String intro = "The following tables show information by reportable segment for 2026, 2025 and 2024 (in millions):";
		String html = "<html><body><div>Note 13 – Segment Information</div>"
				+ "<p>The Company manages its business primarily on a geographic basis, and its reportable segments "
				+ "consist of the Americas, Europe, Greater China, Japan and Rest of Asia Pacific regions overall.</p>"
				+ "<div>" + intro + "</div>"
				+ YEAR_TABLE.formatted("2026", "$198,083", "$127,604")
				+ "<div>Apple Inc. | 2026 Form 10-K | 47</div>"
				+ YEAR_TABLE.formatted("2025", "$178,353", "$111,032")
				+ YEAR_TABLE.formatted("2024", "$167,045", "$101,328")
				+ "<p>A reconciliation follows.</p><div>Other heading</div>"
				+ YEAR_TABLE.formatted("2023", "1", "2")
				+ "</body></html>";
		List<Block.Table> tables = HtmlExtractor.extract(html.getBytes(StandardCharsets.UTF_8)).stream()
			.filter(b -> b instanceof Block.Table).map(b -> (Block.Table) b).toList();

		assertThat(tables).hasSize(4);
		for (Block.Table t : tables.subList(0, 3)) {
			assertThat(t.heading()).isEqualTo("Note 13 – Segment Information");
			assertThat(t.units()).isEqualTo(intro);
		}
		assertThat(tables.get(1).rows().get(0)).startsWith("Net sales | 2025 Americas | $178,353");
		// A real paragraph breaks the run: the next table uses its own heading and has no inherited units.
		assertThat(tables.get(3).heading()).isEqualTo("Other heading");
		assertThat(tables.get(3).units()).isNull();
	}

}
