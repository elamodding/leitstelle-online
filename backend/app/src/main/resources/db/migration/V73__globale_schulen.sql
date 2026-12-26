-- Globale Schulen gehören niemandem. Das Team baut sie, ihre Lehrgänge beginnen von selbst.
CREATE TABLE global_schools (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type_id    bigint NOT NULL REFERENCES building_types,
    name       text NOT NULL,
    place      text NOT NULL DEFAULT '',
    geom       geography(Point, 4326) NOT NULL,
    active     boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- first_minute: Minute des Tages (deutsche Zeit), in der der erste Lehrgang beginnt. Danach alle every_minutes einer.
CREATE TABLE global_courses (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    school_id        bigint NOT NULL REFERENCES global_schools ON DELETE CASCADE,
    training_id      bigint NOT NULL REFERENCES trainings,
    seats            int NOT NULL,
    price            bigint NOT NULL,
    first_minute     int NOT NULL,
    every_minutes    int NOT NULL,
    duration_minutes int NOT NULL
);
CREATE INDEX global_courses_school_ix ON global_courses (school_id);

ALTER TABLE courses ADD COLUMN global_course_id bigint REFERENCES global_courses ON DELETE SET NULL;
ALTER TABLE courses ADD COLUMN seats int;
CREATE INDEX courses_global_ix ON courses (global_course_id) WHERE global_course_id IS NOT NULL;
