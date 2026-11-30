package saru.api;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import saru.dao.HistoryDAO;
import saru.dao.PostDao;
import saru.model.Post;

/**
 * 履歴の取得
 * GET /api/history?HistoryMode=1
 *   HistoryMode: 1=閲覧  2=いいね  3=ブックマーク
 * 見ている人(=履歴の持ち主)は、ログイン情報(apiUserId)から取る
 */
@WebServlet("/api/history/*")
public class HistoryAPI extends HttpServlet {

	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse res)
			throws ServletException, IOException {
		Integer viewerId = (Integer) req.getAttribute("apiUserId");
		if (viewerId == null) {
			ApiJson.error(res, 401, "ログインが必要です");
			return;
		}

		int mode;
		try {
			mode = Integer.parseInt(req.getParameter("HistoryMode"));
		} catch (NumberFormatException e) {
			ApiJson.error(res, 400, "HistoryMode を指定してください");
			return;
		}
		if (mode < HistoryDAO.VIEW || mode > HistoryDAO.BOOKMARK) {
			ApiJson.error(res, 400, "HistoryMode が正しくありません");
			return;
		}

		try {
			String viewerType = PostDao.accountType(viewerId);
			List<Post> posts = HistoryDAO.find(viewerId, mode);
			ApiJson.write(res, 200,
					"{\"mode\":" + mode
					+ ",\"posts\":" + ApiJson.posts(posts, viewerId, viewerType) + "}");
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}
}