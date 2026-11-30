#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
module="$root/enterprise-system-project/recruting"
pg_bin=${PG_BINDIR:-$(pg_config --bindir)}
java=java
if [[ -n ${JAVA_HOME:-} ]]; then
    java="$JAVA_HOME/bin/java"
fi
work=$(mktemp -d "${TMPDIR:-/tmp}/recruiting-lab06-demo.XXXXXX")
app_pid=
db_started=

cleanup() {
    status=$?
    if [[ -n $app_pid ]]; then
        kill "$app_pid" 2>/dev/null || true
        wait "$app_pid" 2>/dev/null || true
    fi
    if [[ -n $db_started ]]; then
        "$pg_bin/pg_ctl" -D "$work/database" -m fast -w stop > "$work/postgres-stop.log" 2>&1 || status=1
    fi
    if [[ $status -eq 0 ]]; then
        rm -rf -- "$work"
    else
        printf '\nЖурналы демонстрации находятся в %s\n' "$work" >&2
    fi
    exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

free_port() {
    python3 -c 'import socket; sock = socket.socket(); sock.bind(("127.0.0.1", 0)); print(sock.getsockname()[1])'
}

cd "$module"
./gradlew bootJar

db_port=$(free_port)
"$pg_bin/initdb" -D "$work/database" -U lab_runner -A trust -E UTF8 --no-locale > "$work/initdb.log"
LC_ALL=C "$pg_bin/pg_ctl" -D "$work/database" -l "$work/postgres.log" -o "-h 127.0.0.1 -p $db_port -k $work" -w start
db_started=yes
db_name=recruiting_lab06_demo
"$pg_bin/createdb" -h 127.0.0.1 -p "$db_port" -U lab_runner "$db_name"

app_port=$(free_port)
api="http://127.0.0.1:$app_port"
JWT_SECRET= "$java" -jar build/libs/recruting.jar \
    --server.address=127.0.0.1 --server.port="$app_port" \
    --spring.datasource.url="jdbc:postgresql://127.0.0.1:$db_port/$db_name" \
    --spring.datasource.username=lab_runner --spring.datasource.password= \
    > "$work/app.log" 2>&1 &
app_pid=$!

for ((attempt = 1; attempt <= 80; attempt++)); do
    if curl --noproxy '*' -fsS --max-time 3 "$api/v3/api-docs" > "$work/openapi.json" 2>/dev/null; then
        break
    fi
    if ! kill -0 "$app_pid" 2>/dev/null; then
        exit 1
    fi
    sleep 1
done
if [[ ! -s $work/openapi.json ]]; then
    exit 1
fi

request() {
    local expected=$1 method=$2 path=$3 token=$4 name=$5
    shift 5
    if [[ -n $token ]]; then
        set -- -H "Authorization: Bearer $token" "$@"
    fi
    local code
    code=$(curl --noproxy '*' -sS --max-time 10 -o "$work/$name.json" -w '%{http_code}' -X "$method" "$@" "$api$path")
    printf '\n%s %s (HTTP %s)\n' "$method" "$path" "$code"
    if [[ $path != /auth/login ]]; then
        cat "$work/$name.json"
        printf '\n'
    fi
    [[ $code == "$expected" ]]
}

json_field() {
    python3 -c 'import json, sys; print(json.load(sys.stdin)[sys.argv[1]])' "$2" < "$work/$1.json"
}

booking_path() {
    python3 - "$work/$1.json" "$candidate_slots" <<'PY'
import json, sys
from urllib.parse import urlencode

with open(sys.argv[1]) as source:
    slot = json.load(source)
if isinstance(slot, list):
    slot, = slot
query = urlencode({"expectedStartsAt": slot["startsAt"], "expectedEndsAt": slot["endsAt"]})
print(f'{sys.argv[2]}/{slot["id"]}/bookings?{query}')
PY
}

demo_password=$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))')
json=(-H 'Content-Type: application/json')
for account in owner:EMPLOYER candidate-a:APPLICANT candidate-b:APPLICANT; do
    name=${account%:*}
    role=${account#*:}
    email="$name@example.test"
    request 200 POST /auth/register '' "register-$name" "${json[@]}" \
        --data "{\"email\":\"$email\",\"password\":\"$demo_password\",\"type\":\"$role\"}"
    request 200 POST /auth/login '' "login-$name" "${json[@]}" \
        --data "{\"email\":\"$email\",\"password\":\"$demo_password\"}"
    request 200 GET /auth/me "$(json_field "login-$name" token)" "me-$name"
done

owner=$(json_field me-owner id)
candidate_a=$(json_field me-candidate-a id)
candidate_b=$(json_field me-candidate-b id)
owner_token=$(json_field login-owner token)
token_a=$(json_field login-candidate-a token)
token_b=$(json_field login-candidate-b token)

request 200 POST "/employer/vacancy/create/$owner" "$owner_token" vacancy "${json[@]}" \
    --data '{"title":"Системный аналитик","salary":100000}'
request 200 GET /vacancy '' catalog
vacancy=$(python3 -c 'import json, sys; vacancy, = json.load(sys.stdin)["_embedded"]["vacancyDtoList"]; print(vacancy["id"])' < "$work/catalog.json")

request 200 POST "/applicant/$candidate_a" "$token_a" profile-a "${json[@]}" \
    --data '{"newUsername":"Кандидат А","newResumeContent":"Опыт системного анализа"}'
request 200 PUT "/applicant/respond/$candidate_a/$vacancy" "$token_a" response-a
request 200 PUT "/applicant/respond/$candidate_b/$vacancy" "$token_b" response-b
request 200 GET "/employer/vacancy/$vacancy/responses" "$owner_token" inbox
applicants=$(python3 -c 'import json, sys
rows = json.load(sys.stdin)
assert len(rows) == 2 and all(r["responseStatus"] == "WAITING" for r in rows)
assert any(r["resumeContent"] == "Опыт системного анализа" for r in rows)
print(*(r["applicantId"] for r in rows))' < "$work/inbox.json")
for applicant in $applicants; do
    request 200 PUT "/employer/feedback/$owner/$vacancy/$applicant/APPROVED" "$owner_token" "approval-$applicant"
done
request 200 GET "/applicant/feedback/$candidate_a" "$token_a" feedback-a
python3 -c 'import json, sys; row, = json.load(sys.stdin)["_embedded"]["vacancyResponseDtoList"]; assert row["responseStatus"] == "APPROVED"' < "$work/feedback-a.json"

starts_at=$(python3 -c 'from datetime import datetime, timedelta, timezone; print((datetime.now(timezone.utc) + timedelta(days=1)).strftime("%Y-%m-%dT%H:%M:%SZ"))')
rescheduled_at=$(python3 -c 'from datetime import datetime, timedelta; import sys; print((datetime.fromisoformat(sys.argv[1].replace("Z", "+00:00")) + timedelta(minutes=30)).strftime("%Y-%m-%dT%H:%M:%SZ"))' "$starts_at")
owner_slots="/employer/vacancy/$vacancy/interview-slots"
candidate_slots="/applicant/vacancy/$vacancy/interview-slots"
request 201 POST "$owner_slots" "$owner_token" slot "${json[@]}" \
    --data "{\"startsAt\":\"$starts_at\",\"bookingCutoffMinutes\":60,\"durationMinutes\":45}"
[[ $(json_field slot bookingCutoffMinutes) == 60 ]]
[[ $(json_field slot durationMinutes) == 45 ]]
slot_id=$(json_field slot id)
request 200 GET "$owner_slots" "$owner_token" schedule
request 200 GET "$candidate_slots" "$token_a" available

start_path="$owner_slots/$slot_id/start"
request 200 PUT "$start_path" "$owner_token" rescheduled-slot "${json[@]}" --data "{\"startsAt\":\"$rescheduled_at\"}"
[[ $(json_field rescheduled-slot startsAt) == "$rescheduled_at" ]]
request 409 POST "$(booking_path available)" "$token_a" stale-start

duration_path="$owner_slots/$slot_id/duration"
request 200 PUT "$duration_path" "$owner_token" resized-slot "${json[@]}" --data '{"durationMinutes":60}'
[[ $(json_field resized-slot durationMinutes) == 60 ]]
request 409 POST "$(booking_path rescheduled-slot)" "$token_a" stale-end

request 201 POST "$owner_slots" "$owner_token" unused-slot "${json[@]}" --data "{\"startsAt\":\"$starts_at\"}"
unused_slot_id=$(json_field unused-slot id)
request 204 DELETE "$owner_slots/$unused_slot_id" "$owner_token" deleted-slot
request 404 POST "$(booking_path unused-slot)" "$token_a" deleted-slot-booking

cutoff_path="$owner_slots/$slot_id/booking-cutoff"
request 200 PUT "$cutoff_path" "$owner_token" cutoff-closed "${json[@]}" --data '{"bookingCutoffMinutes":1500}'
request 200 GET "$candidate_slots" "$token_a" closed-slots
[[ $(cat "$work/closed-slots.json") == '[]' ]]
request 409 POST "$(booking_path resized-slot)" "$token_a" closed-booking
request 200 PUT "$cutoff_path" "$owner_token" cutoff-reopened "${json[@]}" --data '{"bookingCutoffMinutes":60}'

book() {
    curl --noproxy '*' -sS --max-time 10 -o "$work/booking-$1.json" -w '%{http_code}' -X POST \
        -H "Authorization: Bearer $2" "$api$(booking_path "available-$1")" > "$work/status-$1"
}

request 200 GET "$candidate_slots" "$token_a" available-a
request 200 GET "$candidate_slots" "$token_b" available-b
book a "$token_a" &
first_request=$!
book b "$token_b" &
second_request=$!
wait "$first_request"
wait "$second_request"
first_status=$(cat "$work/status-a")
second_status=$(cat "$work/status-b")
printf '\nОдновременное бронирование (HTTP %s, %s)\n' "$first_status" "$second_status"
case "$first_status/$second_status" in
    201/409) winner=$candidate_a; winner_token=$token_a; next_token=$token_b; booking_file=booking-a ;;
    409/201) winner=$candidate_b; winner_token=$token_b; next_token=$token_a; booking_file=booking-b ;;
    *) exit 1 ;;
esac
booking_id=$(json_field "$booking_file" id)

request 409 PUT "$start_path" "$owner_token" move-booked-slot "${json[@]}" --data "{\"startsAt\":\"$starts_at\"}"
request 409 PUT "$duration_path" "$owner_token" resize-booked-slot "${json[@]}" --data '{"durationMinutes":30}'
request 200 GET /applicant/interview-bookings "$winner_token" candidate-history
request 409 PUT "/employer/feedback/$owner/$vacancy/$winner/DECLINED" "$owner_token" guarded-feedback
request 409 PUT "/applicant/respond/$winner/$vacancy" "$winner_token" guarded-response
request 200 DELETE "/applicant/interview-bookings/$booking_id" "$winner_token" cancelled
request 409 DELETE "$owner_slots/$slot_id" "$owner_token" guarded-slot-delete
request 200 PUT "$duration_path" "$owner_token" resize-after-cancellation "${json[@]}" --data '{"durationMinutes":30}'
request 200 GET /applicant/interview-bookings "$winner_token" history-after-resize
python3 -c 'import json, sys; history = json.load(sys.stdin); assert any(item["id"] == int(sys.argv[1]) and item["endsAt"] == sys.argv[2] for item in history)' "$booking_id" "$(json_field "$booking_file" endsAt)" < "$work/history-after-resize.json"
request 200 GET "$candidate_slots" "$next_token" available-next
request 201 POST "$(booking_path available-next)" "$next_token" rebooked
[[ $(json_field rebooked endsAt) == "$(json_field resize-after-cancellation endsAt)" ]]
rebooked_id=$(json_field rebooked id)
request 200 DELETE "/employer/vacancy/$vacancy/interview-bookings/$rebooked_id" "$owner_token" employer-cancelled
request 200 GET /applicant/interview-bookings "$next_token" cancelled-by-employer-history
python3 -c 'import json, sys; history = json.load(sys.stdin); assert any(item["id"] == int(sys.argv[1]) and item["cancelledByEmployer"] and item["cancelledAt"] for item in history)' "$rebooked_id" < "$work/cancelled-by-employer-history.json"
request 409 POST "$(booking_path available-next)" "$winner_token" employer-cancelled-slot
request 409 PUT "$duration_path" "$owner_token" resize-cancelled-slot "${json[@]}" --data '{"durationMinutes":45}'
request 200 GET "/employer/vacancy/$vacancy/interview-bookings" "$owner_token" employer-history
request 409 DELETE "/employer/vacancy/delete/$vacancy" "$owner_token" guarded-delete
