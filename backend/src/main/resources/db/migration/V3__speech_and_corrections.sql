-- Progress of long jobs in percent.
ALTER TABLE processing_jobs ADD COLUMN progress int CHECK (progress BETWEEN 0 AND 100);

-- How a version was made: IMPORT (uploaded transcript), SPEECH (transcribed) or EDIT (corrected by a person).
ALTER TABLE transcript_versions ADD COLUMN origin varchar(10) NOT NULL DEFAULT 'IMPORT'
    CHECK (origin IN ('IMPORT', 'SPEECH', 'EDIT'));
ALTER TABLE transcript_versions ALTER COLUMN origin DROP DEFAULT;
ALTER TABLE transcript_versions ADD COLUMN created_by uuid REFERENCES users (id) ON DELETE SET NULL;
ALTER TABLE transcript_versions ADD COLUMN language varchar(10);
ALTER TABLE transcript_versions ADD COLUMN speech_model varchar(100);

-- How sure the speech model was, from 0 to 1. Empty for text that was imported or corrected by a person.
ALTER TABLE transcript_segments ADD COLUMN confidence real CHECK (confidence BETWEEN 0 AND 1);
