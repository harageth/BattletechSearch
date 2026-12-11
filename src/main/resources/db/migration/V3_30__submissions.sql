-- what visitors send from the feedback form: wrong search results, or something they want to search for
-- (user-submissions skill). Nothing about the visitor is stored.
CREATE TABLE submission (
    id         uuid          NOT NULL PRIMARY KEY,
    kind       varchar(255)  NOT NULL,                -- model/SubmissionKind: WRONG_RESULTS, NEW_SEARCH, OTHER
    query      varchar(500),                          -- the search, as typed
    message    varchar(2000) NOT NULL,
    status     varchar(255)  NOT NULL DEFAULT 'NEW',  -- model/SubmissionStatus: NEW, DONE
    created_at timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX submission_status_created ON submission (status, created_at);
