package saru.api;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Locale;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import saru.Config;
import saru.dao.UserDao;

/** GET /api/icon/{userId} → そのユーザーのアイコン画像(ログインしていれば誰でも。見ざるにも見える) */
@WebServlet("/api/icon/*")
public class IconApiServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;

	private Path uploadRoot;

	@Override
	public void init() throws ServletException {
		try {
			uploadRoot = Config.load(getServletContext()).uploadDir;
		} catch (IOException e) {
			throw new ServletException(e);
		}
	}

	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		String path = req.getPathInfo() == null ? "" : req.getPathInfo().substring(1);
		int userId;
		try {
			userId = Integer.parseInt(path);
		} catch (NumberFormatException e) {
			res.sendError(404);
			return;
		}
		try {
			String iconName = UserDao.findIconPathById(userId);
			if (iconName == null || iconName.isBlank()) { // アイコン未設定
				res.sendError(404);
				return;
			}
			Path dir = uploadRoot.resolve("icons").normalize();
			Path file = dir.resolve(iconName).normalize();
			if (!file.startsWith(dir) || !Files.isRegularFile(file)) {
				res.sendError(404);
				return;
			}
			res.setContentType(contentType(iconName));
			res.setContentLengthLong(Files.size(file));
			res.setHeader("Cache-Control", "private, max-age=60");
			try (OutputStream out = res.getOutputStream()) {
				Files.copy(file, out);
			}
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	private static String contentType(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		if (n.endsWith(".png")) return "image/png";
		if (n.endsWith(".gif")) return "image/gif";
		return "image/jpeg";
	}
}