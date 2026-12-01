package saru.api;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import saru.dao.CommentDAO;
import saru.dao.PostDao;
import saru.model.Comment;

/**
 * コメントAPI(ログイン確認と user_id の取り出しは ApiFilter に任せる)
 *  GET  /api/comment?Post_id=1   コメント一覧
 *  POST /api/comment             Post_id, body を送ってコメントを保存
 */
@WebServlet("/api/comment")
public class CommentAPI extends HttpServlet {
	private static final long serialVersionUID = 1L;

	private static final int MAX_BODY = 500; // comments.body は varchar(500)

	// ---------- コメント一覧 ----------
	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		Integer viewerId = (Integer) req.getAttribute("apiUserId");
		if (viewerId == null) {
			ApiJson.error(res, 401, "ログインが必要です");
			return;
		}

		int postId;
		try {
			postId = Integer.parseInt(req.getParameter("Post_id"));
		} catch (NumberFormatException e) {
			ApiJson.error(res, 400, "Post_id が正しくありません");
			return;
		}

		try {
			// 見てはいけない投稿のコメントは見せない
			if (PostDao.findById(viewerId, postId) == null) {
				ApiJson.error(res, 404, "投稿が見つかりません");
				return;
			}
			List<Comment> list = CommentDAO.findCommentList(viewerId, postId);

			StringBuilder json = new StringBuilder("[");
			for (int i = 0; i < list.size(); i++) {
				Comment c = list.get(i);
				if (i > 0) json.append(",");
				json.append("{\"id\":").append(c.getId())
					.append(",\"post_id\":").append(c.getPost_id())
					.append(",\"user_id\":").append(c.getUser_id())
					.append(",\"userName\":").append(quote(c.getAuthor_user_name()))
					.append(",\"body\":").append(quote(c.getBody()))
					.append(",\"created_at\":").append(quote(String.valueOf(c.getCreated_at())))
					.append(",\"timeAgo\":").append(quote(timeAgo(c.getCreated_at())))
					.append(",\"likeCount\":").append(c.getLike_count())
					.append(",\"liked\":").append(c.isLiked())
					.append("}");
			}
			json.append("]");
			ApiJson.write(res, 200, json.toString());
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	// ---------- コメントを保存 ----------
	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		req.setCharacterEncoding("UTF-8");
		Integer userId = (Integer) req.getAttribute("apiUserId");
		if (userId == null) {
			ApiJson.error(res, 401, "ログインが必要です");
			return;
		}

		int postId;
		try {
			postId = Integer.parseInt(req.getParameter("Post_id"));
		} catch (NumberFormatException e) {
			ApiJson.error(res, 400, "Post_id を指定してください");
			return;
		}

		String body = trim(req.getParameter("body"));
		if (body.isEmpty()) {
			ApiJson.error(res, 400, "コメントを入力してください");
			return;
		}
		if (body.codePointCount(0, body.length()) > MAX_BODY) {
			ApiJson.error(res, 400, "コメントは" + MAX_BODY + "文字までです");
			return;
		}

		try {
			if (PostDao.findById(userId, postId) == null) { // 見てはいけない投稿にはコメントさせないｓ
				ApiJson.error(res, 404, "投稿が見つかりません");
				return;
			}
			int id = CommentDAO.create(postId, userId, body);
			ApiJson.write(res, 201, "{\"id\":" + id + "}");
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	/** 「3分前」のような表示 */
	private static String timeAgo(LocalDateTime t) {
		if (t == null) return "";
		long s = Duration.between(t, LocalDateTime.now()).getSeconds();
		if (s < 60) return "たった今";
		if (s < 3600) return (s / 60) + "分前";
		if (s < 86400) return (s / 3600) + "時間前";
		return (s / 86400) + "日前";
	}

	/** JSONの文字列にする(" や改行をエスケープ) */
	private static String quote(String v) {
		if (v == null) return "null";
		StringBuilder sb = new StringBuilder("\"");
		for (char c : v.toCharArray()) {
			switch (c) {
			case '"': sb.append("\\\""); break;
			case '\\': sb.append("\\\\"); break;
			case '\n': sb.append("\\n"); break;
			case '\r': sb.append("\\r"); break;
			case '\t': sb.append("\\t"); break;
			default:
				if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
				else sb.append(c);
			}
		}
		return sb.append("\"").toString();
	}

	private static String trim(String s) {
		return s == null ? "" : s.trim();
	}
}