FROM postgres:16-alpine

COPY schema.sql /docker-entrypoint-initdb.d/01-schema.sql
COPY dummy.sql /docker-entrypoint-initdb.d/02-dummy.sql
