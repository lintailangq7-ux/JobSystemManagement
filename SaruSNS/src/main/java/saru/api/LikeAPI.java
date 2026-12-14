package saru.api;

import java.io.IOException;
import java.sql.SQLException;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import saru.dao.LikeDAO;
import saru.dao.PostDao;
import saru.model.Post;

/** POST /api/like  postId と liked(true/false)を送る */
@WebServlet("/api/like")
public class LikeAPI extends HttpServlet {
	private static final long serialVersionUID = 1L;

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		Integer userId = (Integer) req.getAttribute("apiUserId");
		if (userId == null) {
			ApiJson.error(res, 401, "ログインが必要です");
			return;
		}
		int postId;
		try {
			postId = Integer.parseInt(req.getParameter("postId"));
		} catch (NumberFormatException e) {
			ApiJson.error(res, 400, "postId が正しくありません");
			return;
		}
		boolean liked = "true".equals(req.getParameter("liked"));

		try {
			if (PostDao.findById(userId, postId) == null) { // 見てはいけない投稿
				ApiJson.error(res, 404, "投稿が見つかりません");
				return;
			}
			LikeDAO.set(userId, postId, liked);
			Post p = PostDao.findById(userId, postId); // 最新の件数を読み直す
			ApiJson.write(res, 200, "{\"liked\":" + p.isLiked() + ",\"likeCount\":" + p.getLikeCount() + "}");
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}
}
