-- Non-login actor used for automated jobs (monthly closing, reminders, expiry). Cannot authenticate:
-- status DISABLED and the password hash is not a valid BCrypt hash.
INSERT INTO users (id, full_name, email, password_hash, status)
VALUES ('00000000-0000-0000-0000-0000000000aa', 'System Scheduler', 'system@fbn.internal', '!disabled!', 'DISABLED');
