package saru.model;

public class PassWord {
	private int id;
	public String user_mail;
	
	public PassWord(int id,String user_mail) {
	this.id=id;
	this.user_mail=user_mail;
	}
	
	public int getId() { return id; }
	public void setId(int id) { this.id = id; }

	public String getUser_Mail() { return user_mail; }
	public void setUser_Mail(String username) { this.user_mail = username; }
}