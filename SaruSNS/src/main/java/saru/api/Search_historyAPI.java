package saru.api;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import saru.dao.Search_historyDAO;
import saru.model.Search_history;

/**
 * 検索履歴の API(自分の履歴だけ)
 *   GET    /api/search-history?limit=20  → 履歴の一覧(新しい順)
 *   POST   /api/search-history           → 履歴を1件保存
 *                                          type=text  : keyword
 *                                          type=voice : filePath, durationSec, mfcc (すべて任意)
 *                                          type=image : filePath, dhash (すべて任意)
 *   DELETE /api/search-history/{id}      → 履歴を1件消す
 *   DELETE /api/search-history           → 履歴を全部消す
 */
@WebServlet("/api/search-history/*")
public class Search_historyAPI extends HttpServlet {
	private static final long serialVersionUID = 1L;

	// ---------------- 一覧 ----------------
	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		Integer userId = (Integer) req.getAttribute("apiUserId");
		if (userId == null) {
			res.sendError(401);
			return;
		}
		int limit = 20;
		String l = req.getParameter("limit");
		if (l != null) {
			try {
				limit = Math.max(1, Math.min(100, Integer.parseInt(l.trim())));
			} catch (NumberFormatException e) {
				// 数字でなければ、既定の20件
			}
		}
		try {
			List<Search_history> list = Search_historyDAO.find(userId, limit);
			writeJson(res, 200, toJson(list));
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	// ---------------- 保存 ----------------
	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		Integer userId = (Integer) req.getAttribute("apiUserId");
		if (userId == null) {
			res.sendError(401);
			return;
		}
		String type = req.getParameter("type");
		if (type == null) {
			res.sendError(400, "type がありません");
			return;
		}
		try {
			switch (type) {
			case Search_historyDAO.TEXT -> {
				String keyword = req.getParameter("keyword");
				if (keyword == null || keyword.isBlank()) {
					res.sendError(400, "keyword がありません");
					return;
				}
				Search_historyDAO.saveText(userId, keyword);
			}
			case Search_historyDAO.VOICE -> Search_historyDAO.saveVoice(
					userId,
					blankToNull(req.getParameter("filePath")),
					parseInt(req.getParameter("durationSec")),
					blankToNull(req.getParameter("mfcc")));
			case Search_historyDAO.IMAGE -> Search_historyDAO.saveImage(
					userId,
					blankToNull(req.getParameter("filePath")),
					parseLong(req.getParameter("dhash")));
			default -> {
				res.sendError(400, "type が正しくありません");
				return;
			}
			}
			writeJson(res, 201, "{\"ok\":true}");
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	// ---------------- 削除 ----------------
	@Override
	protected void doDelete(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		Integer userId = (Integer) req.getAttribute("apiUserId");
		if (userId == null) {
			res.sendError(401);
			return;
		}
		String info = req.getPathInfo();
		try {
			if (info == null || info.equals("/")) { // 全部消す
				int n = Search_historyDAO.deleteAll(userId);
				writeJson(res, 200, "{\"deleted\":" + n + "}");
				return;
			}
			int id;
			try {
				id = Integer.parseInt(info.substring(1));
			} catch (NumberFormatException e) {
				res.sendError(404);
				return;
			}
			if (!Search_historyDAO.delete(id, userId)) { // 他人の履歴、または存在しない
				res.sendError(404);
				return;
			}
			writeJson(res, 200, "{\"deleted\":1}");
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	// ---------------- JSON を作る部品 ----------------

	/** 履歴の一覧を JSON にする(mfcc は大きいので、一覧には含めない) */
	private static String toJson(List<Search_history> list) {
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < list.size(); i++) {
			if (i > 0) sb.append(',');
			Search_history h = list.get(i);
			sb.append("{\"id\":").append(h.getId())
					.append(",\"type\":").append(str(h.getType()))
					.append(",\"keyword\":").append(str(h.getKeyword()))
					.append(",\"filePath\":").append(str(h.getFilePath()))
					.append(",\"durationSec\":").append(h.getDurationSec() == null ? "null" : h.getDurationSec())
					// dhash は 2^53 を超えることがあり、Dart(Web)で丸められるので、文字にして返す
					.append(",\"dhash\":").append(h.getDhash() == null ? "null" : str(String.valueOf(h.getDhash())))
					.append(",\"searchedAt\":").append(h.getSearchedAt())
					.append('}');
		}
		return sb.append(']').toString();
	}

	/** JSON の文字列にする(null は null、記号と改行は、打ち消す) */
	private static String str(String s) {
		if (s == null) return "null";
		StringBuilder sb = new StringBuilder("\"");
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			switch (c) {
			case '"' -> sb.append("\\\"");
			case '\\' -> sb.append("\\\\");
			case '\n' -> sb.append("\\n");
			case '\r' -> sb.append("\\r");
			case '\t' -> sb.append("\\t");
			default -> {
				if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
				else sb.append(c);
			}
			}
		}
		return sb.append('"').toString();
	}

	private static void writeJson(HttpServletResponse res, int status, String json) throws IOException {
		res.setStatus(status);
		res.setContentType("application/json");
		res.setCharacterEncoding("UTF-8");
		res.setHeader("Cache-Control", "no-store");
		res.getWriter().write(json);
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

	private static Integer parseInt(String s) {
		if (s == null || s.isBlank()) return null;
		try {
			return Integer.valueOf(s.trim());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static Long parseLong(String s) {
		if (s == null || s.isBlank()) return null;
		try {
			return Long.valueOf(s.trim());
		} catch (NumberFormatException e) {
			return null;
		}
	}
}