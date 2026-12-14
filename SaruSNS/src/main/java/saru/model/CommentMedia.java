package saru.model;

public class CommentMedia {
	private int id;
	private final String type;     // "image" または "audio"
	private final String filePath; // 保存したファイル名

	public CommentMedia(int id, String type, String filePath) {
		this.id = id;
		this.type = type;
		this.filePath = filePath;
	}

	public CommentMedia(String type, String filePath) {
		this(0, type, filePath);
	}

	public int getId() { return id; }
	public String getType() { return type; }
	public String getFilePath() { return filePath; }
}