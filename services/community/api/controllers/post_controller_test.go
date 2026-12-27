/*
 * Licensed under the Apache License, Version 2.0 (the “License”);
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an “AS IS” BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package controllers

import (
	"bytes"
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/gorilla/mux"
	"go.mongodb.org/mongo-driver/mongo"
	"go.mongodb.org/mongo-driver/mongo/options"
)

// newUnreachableMongoServer returns a Server whose Mongo client points at a
// closed port, so any database call fails quickly with a server selection
// error. This drives the controllers' error paths without a running database.
func newUnreachableMongoServer(t *testing.T) *Server {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	client, err := mongo.Connect(ctx, options.Client().
		ApplyURI("mongodb://127.0.0.1:1").
		SetServerSelectionTimeout(200*time.Millisecond).
		SetConnectTimeout(200*time.Millisecond))
	if err != nil {
		t.Fatalf("mongo.Connect: %v", err)
	}
	return &Server{Client: client}
}

// assertSingleJSONResponse checks that the handler wrote the expected status
// and exactly one JSON document. A handler that keeps writing after an error
// response produces a second concatenated document, which clients cannot parse.
func assertSingleJSONResponse(t *testing.T, rec *httptest.ResponseRecorder, wantStatus int) {
	t.Helper()
	if rec.Code != wantStatus {
		t.Errorf("status = %d, want %d", rec.Code, wantStatus)
	}
	dec := json.NewDecoder(bytes.NewReader(rec.Body.Bytes()))
	var first interface{}
	if err := dec.Decode(&first); err != nil {
		t.Fatalf("response body is not valid JSON: %v\nbody: %s", err, rec.Body.String())
	}
	if dec.More() {
		t.Errorf("response body contains more than one JSON document\nbody: %s", rec.Body.String())
	}
}

func TestGetPostByIDErrorWritesSingleResponse(t *testing.T) {
	server := newUnreachableMongoServer(t)
	req := httptest.NewRequest(http.MethodGet, "/community/api/v2/community/posts/does-not-exist", nil)
	req = mux.SetURLVars(req, map[string]string{"postID": "does-not-exist"})
	rec := httptest.NewRecorder()

	server.GetPostByID(rec, req)

	assertSingleJSONResponse(t, rec, http.StatusBadRequest)
}

func TestAddNewPostErrorWritesSingleResponse(t *testing.T) {
	server := newUnreachableMongoServer(t)
	body := strings.NewReader(`{"title":"a title","content":"some content"}`)
	req := httptest.NewRequest(http.MethodPost, "/community/api/v2/community/posts", body)
	rec := httptest.NewRecorder()

	server.AddNewPost(rec, req)

	assertSingleJSONResponse(t, rec, http.StatusInternalServerError)
}
