-- The language a user chose for a recording, for example hi. Empty: the speech model detects it.
ALTER TABLE meeting_files ADD COLUMN language varchar(10);
