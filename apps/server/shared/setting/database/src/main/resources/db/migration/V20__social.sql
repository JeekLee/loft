CREATE TABLE loft.social_friend_requests (
 requester_id uuid NOT NULL, addressee_id uuid NOT NULL,
 status text NOT NULL CHECK (status IN ('PENDING','DECLINED')),
 created_at timestamptz NOT NULL,
 PRIMARY KEY(requester_id,addressee_id), CHECK(requester_id <> addressee_id)
);
CREATE INDEX social_friend_requests_received ON loft.social_friend_requests(addressee_id,status);
CREATE TABLE loft.social_friendships (
 user_low uuid NOT NULL,user_high uuid NOT NULL,created_at timestamptz NOT NULL,
 PRIMARY KEY(user_low,user_high),CHECK(user_low < user_high)
);
CREATE INDEX social_friendships_high ON loft.social_friendships(user_high);
CREATE TABLE loft.social_settings (user_id uuid PRIMARY KEY,accepts_requests boolean NOT NULL DEFAULT true);
