package com.praxis.lab.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Rejects files that are not the real document: viewer stubs, truncated downloads, image-only files. */
public final class FileValidator {

	public static final long MIN_FILING_BYTES = 100 * 1024;
	public static final int MIN_WORDS = 200;
	public static final String VIEWER_MARKER = "XBRL Viewer";

	private FileValidator() {
	}

	public static boolean isFiling(String filename, String docType) {
		String f = filename.toLowerCase(Locale.ROOT);
		String t = docType == null ? "" : docType.toUpperCase(Locale.ROOT);
		return t.startsWith("10-K") || t.startsWith("10-Q") || f.endsWith(".htm") || f.endsWith(".html");
	}

	/** @return rejection reasons; empty means the file is valid. */
	public static List<String> validate(String filename, String docType, long sizeBytes, String rawText,
			String extractedText) {
		List<String> reasons = new ArrayList<>();
		if (isFiling(filename, docType) && sizeBytes < MIN_FILING_BYTES) {
			reasons.add(String.format("filing is %,d bytes (under 100 KB)", sizeBytes));
		}
		if ((rawText != null && rawText.contains(VIEWER_MARKER))
				|| (extractedText != null && extractedText.contains(VIEWER_MARKER))) {
			reasons.add("contains \"" + VIEWER_MARKER + "\" (viewer page, not the document)");
		}
		int words = extractedText == null ? 0 : TextUtil.countWords(extractedText);
		if (words < MIN_WORDS) {
			reasons.add(words + " words of text extracted (minimum " + MIN_WORDS + ")");
		}
		return reasons;
	}

}
