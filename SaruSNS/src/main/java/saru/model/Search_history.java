package saru.model;

import saru.AccountType;

/** 検索履歴1件(search_history テーブルの1行) */
public class Search_history {
	private int id;
	private int userId;
	private String type;        // text / voice / image
	private String keyword;     // 文字検索のときだけ
	private String filePath;    // 音声・画像のファイル名(なければ null)
	private Integer durationSec; // 音声の長さ(秒)。なければ null
	private Long dhash;         // 画像の指紋。なければ null
	private String mfcc;        // 音声の特徴。なければ null
	private long searchedAt;    // 検索した日時(ミリ秒)

	// 持ち主の情報(Post と同じ形)
	private String authorUser_name = "";
	private String authorUser_mail = "";
	private AccountType authorType;

	public int getId() { return id; }
	public void setId(int id) { this.id = id; }

	public int getUserId() { return userId; }
	public void setUserId(int userId) { this.userId = userId; }

	public String getType() { return type; }
	public void setType(String type) { this.type = type; }

	public String getKeyword() { return keyword; }
	public void setKeyword(String keyword) { this.keyword = keyword; }

	public String getFilePath() { return filePath; }
	public void setFilePath(String filePath) { this.filePath = filePath; }

	public Integer getDurationSec() { return durationSec; }
	public void setDurationSec(Integer durationSec) { this.durationSec = durationSec; }

	public Long getDhash() { return dhash; }
	public void setDhash(Long dhash) { this.dhash = dhash; }

	public String getMfcc() { return mfcc; }
	public void setMfcc(String mfcc) { this.mfcc = mfcc; }

	public long getSearchedAt() { return searchedAt; }
	public void setSearchedAt(long searchedAt) { this.searchedAt = searchedAt; }

	public String getAuthorUser_name() { return authorUser_name; }
	public void setAuthorUser_name(String authorUser_name) { this.authorUser_name = authorUser_name; }

	public String getAuthorUser_mail() { return authorUser_mail; }
	public void setAuthorUser_mail(String authorUser_mail) { this.authorUser_mail = authorUser_mail; }

	public AccountType getAuthorType() { return authorType; }
	public void setAuthorType(AccountType authorType) { this.authorType = authorType; }
}