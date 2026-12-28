package com.praxis.lab.tutor;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the calculations in a reply. A computed answer (difference, percent, ratio) must show its arithmetic, for
 * example "2,559,320 - 2,406,032 = 153,288": every input number must appear in the cited passages and the result must
 * be right at the precision shown. Any equation in any reply is checked the same way.
 */
public final class ArithmeticCheck {

	public enum Problem {
		NONE, NO_CALCULATION, INPUT_NOT_IN_PASSAGES, WRONG_ARITHMETIC
	}

	/** A question whose answer has to be computed from passage figures. */
	private static final Pattern COMPUTATION_QUESTION = Pattern.compile("(?i)\\bby\\s+how\\s+much\\b"
			+ "|\\bhow\\s+much\\s+(did|has|have|had)\\b.{0,80}\\b(grow|grew|change|changed|increase|increased|decrease"
			+ "|decreased|fall|fell|rise|rose|decline|declined|drop|dropped)\\b"
			+ "|\\bpercent(age)?\\b|\\bratio\\b|\\bshare\\s+of\\b|\\bdivided\\s+by\\b|\\bdifference\\s+between\\b");

	/** A number as written: "2,559,320", "17.95", "$4.2", with thousands commas in the right places. */
	private static final String NUM = "\\$?\\s?(?:\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)%?";
	private static final String OPERAND = "(?:\\(\\s*)*" + NUM + "(?:\\s*\\))*";
	/** "expression = result", at least one operator; units are removed before matching. */
	private static final Pattern EQUATION = Pattern.compile("(" + OPERAND + "(?:\\s*[-+−–*/×÷x]\\s*" + OPERAND
			+ ")+)\\s*=\\s*\\$?\\s?(-?\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|-?\\d+(?:\\.\\d+)?)\\s*(%)?");
	private static final Pattern UNITS = Pattern.compile("(?i)\\s*\\b(million|billion|thousand|trillion)s?\\b");
	private static final Pattern NUMBER = Pattern.compile("\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?");
	private static final BigDecimal HUNDRED = new BigDecimal(100);
	private static final MathContext MC = MathContext.DECIMAL64;

	private ArithmeticCheck() {
	}

	/** True if the reply shows at least one "expression = result". */
	public static boolean hasEquation(String reply) {
		return !equations(reply).isEmpty();
	}

	public static boolean isComputationQuestion(String question) {
		return question != null && COMPUTATION_QUESTION.matcher(question).find();
	}

	/**
	 * @param computation whether the question needs a computed answer (then at least one equation is required)
	 * @param citedText the text of the passages the reply cites
	 */
	public static Problem check(String reply, boolean computation, String citedText) {
		List<Equation> equations = equations(reply);
		if (equations.isEmpty()) {
			return computation ? Problem.NO_CALCULATION : Problem.NONE;
		}
		// Inputs come from the cited passages or from an earlier step of the same calculation:
		// "331,839 - 281,724 = 50,115; 50,115 / 281,724 * 100 = 17.8%".
		Set<BigDecimal> inPassages = new HashSet<>(numbers(citedText));
		for (Equation e : equations) {
			for (BigDecimal input : e.inputs()) {
				if (input.compareTo(HUNDRED) != 0 && !inPassages.contains(input.stripTrailingZeros())) {
					return Problem.INPUT_NOT_IN_PASSAGES;
				}
			}
			if (!e.correct()) {
				return Problem.WRONG_ARITHMETIC;
			}
			inPassages.add(e.result().stripTrailingZeros());
		}
		return Problem.NONE;
	}

	record Equation(List<BigDecimal> inputs, BigDecimal value, BigDecimal result, int decimals, boolean percent) {

		/** Right within one unit of the result's last decimal; a percent may be written as a fraction or times 100. */
		boolean correct() {
			if (value == null) {
				return false;
			}
			BigDecimal tolerance = BigDecimal.ONE.movePointLeft(decimals);
			if (value.subtract(result).abs().compareTo(tolerance) < 0) {
				return true;
			}
			return percent && value.multiply(HUNDRED).subtract(result).abs().compareTo(tolerance) < 0;
		}

	}

	static List<Equation> equations(String reply) {
		List<Equation> out = new ArrayList<>();
		if (reply == null) {
			return out;
		}
		String text = UNITS.matcher(reply.replace('\u2212', '-')).replaceAll("");
		Matcher m = EQUATION.matcher(text);
		while (m.find()) {
			String left = balanced(m.group(1).strip());
			String result = m.group(2);
			int decimals = result.contains(".") ? result.length() - result.indexOf('.') - 1 : 0;
			out.add(new Equation(literals(left), evaluate(left), new BigDecimal(result.replace(",", "")), decimals,
					m.group(3) != null));
		}
		return out;
	}

	/** Drops unmatched outer parentheses: "(132,175 / 478,834 * 100" from "(132,175 / 478,834 * 100 = 27.6%)". */
	static String balanced(String expr) {
		String e = expr;
		while (e.startsWith("(") && count(e, '(') > count(e, ')')) {
			e = e.substring(1).strip();
		}
		while (e.endsWith(")") && count(e, ')') > count(e, '(')) {
			e = e.substring(0, e.length() - 1).strip();
		}
		return e;
	}

	private static long count(String s, char c) {
		return s.chars().filter(x -> x == c).count();
	}

	private static List<BigDecimal> literals(String expr) {
		List<BigDecimal> out = new ArrayList<>();
		Matcher m = NUMBER.matcher(expr);
		while (m.find()) {
			out.add(new BigDecimal(m.group().replace(",", "")));
		}
		return out;
	}

	/** Every number in the text, commas removed and trailing zeros stripped, for membership checks. */
	static Set<BigDecimal> numbers(String text) {
		Set<BigDecimal> out = new HashSet<>();
		if (text == null) {
			return out;
		}
		Matcher m = NUMBER.matcher(text);
		while (m.find()) {
			out.add(new BigDecimal(m.group().replace(",", "")).stripTrailingZeros());
		}
		return out;
	}

	/** Evaluates + - * / and parentheses; $ and % signs are ignored. Null if it cannot be parsed. */
	static BigDecimal evaluate(String expr) {
		String e = expr.replace("$", "").replace("%", "").replace(",", "").replace('−', '-').replace('–', '-')
			.replace('×', '*').replace('÷', '/').replaceAll("(?<=[\\d)\\s])x(?=[\\s\\d(])", "*").replaceAll("\\s+", "");
		try {
			Parser p = new Parser(e);
			BigDecimal v = p.expression();
			return p.pos == e.length() ? v : null;
		}
		catch (RuntimeException ex) {
			return null;
		}
	}

	private static final class Parser {

		private final String s;
		private int pos;

		Parser(String s) {
			this.s = s;
		}

		BigDecimal expression() {
			BigDecimal v = term();
			while (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) {
				char op = s.charAt(pos++);
				BigDecimal r = term();
				v = op == '+' ? v.add(r) : v.subtract(r);
			}
			return v;
		}

		BigDecimal term() {
			BigDecimal v = factor();
			while (pos < s.length() && (s.charAt(pos) == '*' || s.charAt(pos) == '/')) {
				char op = s.charAt(pos++);
				BigDecimal r = factor();
				v = op == '*' ? v.multiply(r) : v.divide(r, MC);
			}
			return v;
		}

		BigDecimal factor() {
			if (s.charAt(pos) == '(') {
				pos++;
				BigDecimal v = expression();
				if (s.charAt(pos++) != ')') {
					throw new IllegalArgumentException("missing )");
				}
				return v;
			}
			if (s.charAt(pos) == '-') {
				pos++;
				return factor().negate();
			}
			int start = pos;
			while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) {
				pos++;
			}
			return new BigDecimal(s.substring(start, pos));
		}

	}

}
