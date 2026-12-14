package saru.api;

import java.io.IOException;
import java.sql.SQLException;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import saru.dao.UserDao;
import saru.model.User;

/** POST /api/follow  userId(相手)と following(true/false)を送る */
@WebServlet("/api/follow")
public class FollowAPI extends HttpServlet {
	private static final long serialVersionUID = 1L;

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		Integer viewerId = (Integer) req.getAttribute("apiUserId");
		if (viewerId == null) {
			ApiJson.error(res, 401, "ログインが必要です");
			return;
		}
		int targetId;
		try {
			targetId = Integer.parseInt(req.getParameter("userId"));
		} catch (NumberFormatException e) {
			ApiJson.error(res, 400, "userId が正しくありません");
			return;
		}
		if (targetId == viewerId) {
			ApiJson.error(res, 400, "自分はフォローできません");
			return;
		}
		boolean following = "true".equals(req.getParameter("following"));

		try {
			if (UserDao.findById(viewerId, targetId) == null) {
				ApiJson.error(res, 404, "ユーザーが見つかりません");
				return;
			}
			UserDao.setFollow(viewerId, targetId, following);
			User u = UserDao.findById(viewerId, targetId); // 最新の人数を読み直す
			ApiJson.write(res, 200, "{\"followed\":" + u.isFollowedByViewer()
					+ ",\"followerCount\":" + u.getFollowerCount() + "}");
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}
}