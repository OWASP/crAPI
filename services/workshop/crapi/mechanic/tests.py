#
# Licensed under the Apache License, Version 2.0 (the “License”);
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#         http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an “AS IS” BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
"""
contains all the test cases related to mechanic
"""
from unittest.mock import patch

from crapi.mechanic.models import Mechanic, ServiceComment, ServiceRequest, User
from crapi.user.models import Vehicle, VehicleCompany, VehicleModel
from django.test import Client, TestCase
from django.utils import timezone
from utils import messages
from utils.mock_methods import (
    get_sample_mechanic_data,
    get_sample_user_data,
    mock_jwt_auth_required,
)

patch("utils.jwt.jwt_auth_required", mock_jwt_auth_required).start()


class MechanicSignUpTestCase(TestCase):
    """
    contains all the test cases related to Mechanic SignUp
    Attributes:
        client: Client object used for testing
        mechanic: sample mechanic sign up request body
    """

    def setUp(self):
        """
        stores a sample request body for mechanic signup
        :return: None
        """
        self.client = Client()
        self.mechanic = get_sample_mechanic_data()

    def test_duplicate_email_signup(self):
        """
        creates a dummy mechanic through mechanic signup
        should get a valid response on first signup
        tries to create one more mechanic with the same email id
        should get an error response saying email already registered
        :return: None
        """
        res = self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )
        self.assertEqual(res.status_code, 200)
        res = self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )
        self.assertNotEqual(res.status_code, 200)
        self.assertEqual(res.json()["message"], messages.EMAIL_ALREADY_EXISTS)

    def test_duplicate_mechanic_code(self):
        """
        creates a dummy mechanic through mechanic signup
        should get a valid response on first signup
        tries to create one more mechanic with the same mechanic_code
        should get an error response saying mechanic_code already exists
        :return: None
        """
        res = self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )
        self.assertEqual(res.status_code, 200)

        self.mechanic["email"] = "abcd@example.com"
        res = self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )
        self.assertNotEqual(res.status_code, 200)
        self.assertEqual(res.json()["message"], messages.MEC_CODE_ALREADY_EXISTS)

    def test_no_duplicate(self):
        """
        creates a dummy mechanic through mechanic signup
        should get a valid response on first signup
        tries to create one more mechanic with different email and mechanic_code
        should get a valid response(200) on second signup also
        :return:
        """
        res = self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )
        self.assertEqual(res.status_code, 200)

        self.mechanic["email"] = "abcd@example.com"
        self.mechanic["mechanic_code"] = "TRAC_MEC_4"
        res = self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )
        self.assertEqual(res.status_code, 200)
        self.assertIn(messages.MEC_CREATED.split(":")[0], res.json()["message"])

    def test_jwt_token(self):
        """
        creates a dummy mechanic through mechanic signup
        should get a valid response on signup
        tries to access secure api without token
        should get an error response saying jwt token required
        then tries to access secure api with a valid token
        should get a valid response(200) of the api
        :return: None
        """
        self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )

        res = self.client.get("/workshop/api/mechanic/")
        self.assertNotEqual(res.status_code, 200)
        self.assertEqual(res.json()["message"], messages.JWT_REQUIRED)

        auth_headers = {"HTTP_AUTHORIZATION": "Bearer " + self.mechanic["email"]}
        res = self.client.get("/workshop/api/mechanic/", **auth_headers)
        self.assertEqual(res.status_code, 200)

    def test_invalid_jwt_token(self):
        """
        creates a dummy mechanic through mechanic signup
        should get a valid response on signup
        tries to access secure api with an invalid token
        should get an error response saying token invalid
        :return: None
        """
        res = self.client.get("/workshop/api/mechanic/")
        self.assertNotEqual(res.status_code, 200)

        auth_headers = {"HTTP_AUTHORIZATION": "Bearer invalid.token"}
        res = self.client.get("/workshop/api/mechanic/", **auth_headers)
        self.assertNotEqual(res.status_code, 200)
        self.assertEqual(res.json()["message"], messages.INVALID_TOKEN)

    def test_bad_request(self):
        """
        deletes password field from signup request body
        should get a bad request response
        :return: None
        """
        del [self.mechanic["password"]]
        res = self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )
        self.assertEqual(res.status_code, 400)


class MechanicServiceWorkFlowTestCase(TestCase):
    """
    contains all the test cases related to Mechanic Service WorkFlow
    """

    def setUp(self):
        """
        stores a sample request body for mechanic
        creates a dummy mechanic, a dummy user, a dummy vehicle and corresponding auth tokens
        stores a sample request body for contact mechanic
        creates a dummy service request
        :return: None
        """
        self.client = Client()
        mechanic_data = get_sample_mechanic_data()
        self.mechanic = Mechanic.objects.create(
            id=1,
            mechanic_code=mechanic_data["mechanic_code"],
            user=User.objects.create(
                id=1,
                email=mechanic_data["email"],
                number=mechanic_data["number"],
                password=mechanic_data["password"],
                role=User.ROLE_CHOICES.MECH,
                created_on=timezone.now(),
            ),
        )

        self.client.post(
            "/workshop/api/mechanic/signup",
            self.mechanic,
            content_type="application/json",
        )

        user_data = get_sample_user_data()
        self.user = User.objects.create(
            id=2,
            email=user_data["email"],
            number=user_data["number"],
            password=user_data["password"],
            role=User.ROLE_CHOICES.USER,
            created_on=timezone.now(),
        )
        self.user_auth_headers = {"HTTP_AUTHORIZATION": "Bearer " + user_data["email"]}

        self.mechanic_auth_headers = {
            "HTTP_AUTHORIZATION": "Bearer " + self.mechanic.user.email
        }

        self.vehicle_company = VehicleCompany.objects.create(name="RandomCompany")

        self.vehicle_model = VehicleModel.objects.create(
            fuel_type="1",
            model="NewModel",
            vehicle_img="Image",
            vehiclecompany=self.vehicle_company,
        )

        self.vehicle = Vehicle.objects.create(
            pincode="1234",
            vin="9NFXO86WBWA082766",
            year="2020",
            status="ACTIVE",
            owner=self.user,
            vehicle_model=self.vehicle_model,
        )
        self.contact_mechanic_request_body = {
            "mechanic_api": "https://www.google.com",
            "repeat_request_if_failed": True,
            "number_of_repeats": 5,
            "mechanic_code": self.mechanic.mechanic_code,
            "vin": self.vehicle.vin,
            "problem_details": "My Car is not working",
        }
        self.service_request = ServiceRequest.objects.create(
            vehicle=self.vehicle,
            mechanic=self.mechanic,
            problem_details="My Car is not working",
            status="PENDING",
            created_on=timezone.now(),
            updated_on=timezone.now(),
        )

    def test_create_comment(self):
        """
        creates a dummy service request
        creates a dummy comment for the service request
        should get a valid response on creating comment
        :return: None
        """
        res = self.client.post(
            "/workshop/api/mechanic/service_request/%s/comment"
            % self.service_request.id,
            {"comment": "This is a test comment"},
            content_type="application/json",
            **self.mechanic_auth_headers
        )
        self.assertEqual(res.status_code, 200)
        self.assertEqual(res.json()["comment"], "This is a test comment")

    def test_update_service_request(self):
        """
        updates the status of the service request
        should get a valid response on updating the service request
        :return: None
        """
        res = self.client.put(
            "/workshop/api/mechanic/service_request/%s" % self.service_request.id,
            {"status": "inprogress"},
            content_type="application/json",
            **self.mechanic_auth_headers
        )
        self.assertEqual(res.status_code, 200)
        self.assertEqual(res.json()["status"], "inprogress")

    def test_get_multiple_comments(self):
        """
        creates multiple comments for a service request
        should get a valid response on getting multiple comments
        :return: None
        """
        comments_len = ServiceComment.objects.filter(
            service_request_id=self.service_request.id
        ).count()
        res = self.client.post(
            "/workshop/api/mechanic/service_request/%s/comment"
            % self.service_request.id,
            {"comment": "This is another test comment"},
            content_type="application/json",
            **self.mechanic_auth_headers
        )
        self.assertEqual(res.status_code, 200)
        self.assertEqual(res.json()["comment"], "This is another test comment")

        comments = self.client.get(
            "/workshop/api/mechanic/service_request/%s/comment"
            % self.service_request.id,
            content_type="application/json",
            **self.mechanic_auth_headers
        )
        self.assertEqual(comments.status_code, 200)
        print(comments.json())
        self.assertEqual(len(comments.json()), comments_len + 1)


class MechanicReportAuthorizationTestCase(TestCase):
    def setUp(self):
        self.client = Client()
        self.owner = self.create_user('owner@crapi.test', User.ROLE_CHOICES.USER)
        self.other_user = self.create_user('other@crapi.test', User.ROLE_CHOICES.USER)
        self.mechanic_user = self.create_user('mechanic@crapi.test', User.ROLE_CHOICES.MECH)
        self.admin = self.create_user('admin@crapi.test', User.ROLE_CHOICES.ADMIN)

        company = VehicleCompany.objects.create(name='Test Company')
        model = VehicleModel.objects.create(
            fuel_type=1,
            model='Test Model',
            vehiclecompany=company
        )
        vehicle = Vehicle.objects.create(
            vin='TESTVIN',
            year=2024,
            vehicle_model=model,
            owner=self.owner,
            status='ACTIVE'
        )
        mechanic = Mechanic.objects.create(
            mechanic_code='TEST_MECHANIC',
            user=self.mechanic_user
        )
        self.service_request = ServiceRequest.objects.create(
            mechanic=mechanic,
            vehicle=vehicle,
            problem_details='Test service request',
            created_on=timezone.now()
        )

    def create_user(self, email, role):
        return User.objects.create(
            email=email,
            password='test-password',
            created_on=timezone.now(),
            role=role
        )

    def get_report(self, user):
        return self.client.get(
            '/workshop/api/mechanic/mechanic_report',
            {'report_id': self.service_request.id},
            HTTP_AUTHORIZATION='Bearer ' + user.email
        )

    def test_vehicle_owner_can_view_report(self):
        response = self.get_report(self.owner)
        self.assertEqual(response.status_code, 200)

    def test_unrelated_user_cannot_view_report(self):
        response = self.get_report(self.other_user)
        self.assertEqual(response.status_code, 404)

    def test_assigned_mechanic_can_view_report(self):
        response = self.get_report(self.mechanic_user)
        self.assertEqual(response.status_code, 200)

    def test_admin_can_view_report(self):
        response = self.get_report(self.admin)
        self.assertEqual(response.status_code, 200)
