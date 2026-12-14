package saru.api;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

import saru.Config;
import saru.dao.CommentDAO;
import saru.dao.PostDao;
import saru.model.Comment;
import saru.model.CommentMedia;

/**
 *  GET  /api/comment?Post_id=1  コメント一覧
 *  POST /api/comment            Post_id, body, images, audios
 */
@MultipartConfig(maxFileSize = 20 * 1024 * 1024, maxRequestSize = 70 * 1024 * 1024)
@WebServlet("/api/comment")
public class CommentAPI extends HttpServlet {
	private static final long serialVersionUID = 1L;

	private static final int MAX_BODY = 500;
	private static final long MAX_IMAGE = 5L * 1024 * 1024;
	private static final Set<String> AUDIO_EXT = Set.of("wav", "mp3", "m4a", "aac", "ogg");
	private Path uploadRoot;

	/** 保存する前のファイル */
	private record Upload(String type, String ext, byte[] data) {}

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
			if (PostDao.findById(viewerId, postId) == null) {
				ApiJson.error(res, 404, "投稿が見つかりません");
				return;
			}
			String viewerType = PostDao.accountType(viewerId);
			List<Comment> list = CommentDAO.findCommentList(viewerId, postId);

			StringBuilder json = new StringBuilder("[");
			for (int i = 0; i < list.size(); i++) {
				Comment c = list.get(i);
				if (i > 0) json.append(",");
				json.append("{\"id\":").append(c.getId())
					.append(",\"post_id\":").append(c.getPost_id())
					.append(",\"userId\":").append(c.getUser_id())
					.append(",\"userName\":").append(quote(c.getAuthor_user_name()))
					.append(",\"body\":").append(quote(c.getBody()))
					.append(",\"created_at\":").append(quote(String.valueOf(c.getCreated_at())))
					.append(",\"timeAgo\":").append(quote(timeAgo(c.getCreated_at())))
					.append(",\"likeCount\":").append(c.getLike_count())
					.append(",\"liked\":").append(c.isLiked())
					.append(",\"media\":[");
				for (int j = 0; j < c.getMedia().size(); j++) {
					CommentMedia m = c.getMedia().get(j);
					boolean blocked = c.getUser_id() != viewerId
					        && (("mizaru".equals(viewerType) && "image".equals(m.getType()))
					        || ("kikazaru".equals(viewerType) && "audio".equals(m.getType())));
					if (j > 0) json.append(",");
					json.append("{\"id\":").append(m.getId())
						.append(",\"type\":").append(quote(m.getType()))
						.append(",\"blocked\":").append(blocked)
						.append("}");
				}
				json.append("]}");
			}
			json.append("]");
			ApiJson.write(res, 200, json.toString());
		} catch (SQLException e) {
			throw new ServletException(e);
		}
	}

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
		req.setCharacterEncoding("UTF-8");
		Integer userId = (Integer) req.getAttribute("apiUserId");
		if (userId == null) {
			ApiJson.error(res, 401, "ログインが必要です");
			return;
		}

		// 先にファイルを読む(上限を超えると IllegalStateException)
		List<Upload> uploads = new ArrayList<>();
		try {
			String ct = req.getContentType();
			if (ct != null && ct.startsWith("multipart/")) {
				int images = 0, audios = 0;
				for (Part p : req.getParts()) {
					boolean image = "images".equals(p.getName());
					if ((!image && !"audios".equals(p.getName())) || p.getSize() == 0) continue;
					if (image ? ++images > 4 : ++audios > 2) {
						ApiJson.error(res, 400, "画像は4枚まで、音声は2つまでです");
						return;
					}
					if (image && p.getSize() > MAX_IMAGE) {
						ApiJson.error(res, 400, "画像は1枚5MBまでです");
						return;
					}
					byte[] data;
					try (InputStream in = p.getInputStream()) {
						data = in.readAllBytes();
					}
					String ext;
					if (image) {
						ext = PostsApiServlet.imageExtension(data);
					} else {
						String name = p.getSubmittedFileName() == null ? "" : p.getSubmittedFileName();
						ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
						if (!AUDIO_EXT.contains(ext)) ext = null;
					}
					if (ext == null) {
						ApiJson.error(res, 400, "使えないファイル形式です");
						return;
					}
					uploads.add(new Upload(image ? "image" : "audio", ext, data));
				}
			}
		} catch (IllegalStateException e) {
			ApiJson.error(res, 413, "ファイルが大きすぎます");
			return;
		}

		int postId;
		try {
			postId = Integer.parseInt(req.getParameter("Post_id"));
		} catch (NumberFormatException e) {
			ApiJson.error(res, 400, "Post_id を指定してください");
			return;
		}
		String body = req.getParameter("body") == null ? "" : req.getParameter("body").trim();
		if (body.isEmpty() && uploads.isEmpty()) {
			ApiJson.error(res, 400, "本文・画像・音声のどれかを入れてください");
			return;
		}
		if (body.codePointCount(0, body.length()) > MAX_BODY) {
			ApiJson.error(res, 400, "コメントは" + MAX_BODY + "文字までです");
			return;
		}

		List<Path> saved = new ArrayList<>();
		boolean done = false;
		try {
			if (PostDao.findById(userId, postId) == null) {
				ApiJson.error(res, 404, "投稿が見つかりません");
				return;
			}
			List<CommentMedia> media = new ArrayList<>();
			for (Upload u : uploads) {
				Path dir = uploadRoot.resolve("image".equals(u.type()) ? "images" : "audio");
				Files.createDirectories(dir);
				Path file = dir.resolve(UUID.randomUUID() + "." + u.ext());
				saved.add(file);
				Files.write(file, u.data());
				media.add(new CommentMedia(u.type(), file.getFileName().toString()));
			}
			int commentId = CommentDAO.create(postId, userId, body, media);
			done = true;
			ApiJson.write(res, 201, "{\"id\":" + commentId + "}");
		} catch (SQLException e) {
			throw new ServletException(e);
		} finally {
			if (!done) {
				for (Path f : saved) Files.deleteIfExists(f); // 失敗したら書いたファイルを消す
			}
		}
	}

	private static String timeAgo(LocalDateTime t) {
		if (t == null) return "";
		long s = Duration.between(t, LocalDateTime.now()).getSeconds();
		if (s < 60) return "たった今";
		if (s < 3600) return (s / 60) + "分前";
		if (s < 86400) return (s / 3600) + "時間前";
		return (s / 86400) + "日前";
	}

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
}