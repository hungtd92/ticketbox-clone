# D1 · Khởi tạo tài khoản và state dùng chung

Chỉ admin vận hành bootstrap, không đưa stack này vào CI. Người quản trị tự chạy các lệnh dưới đây từ thư mục gốc. Giữ kín kết quả plan, output, state và bản sao lưu. Không đưa chúng vào issue hoặc log CI.

## Chuẩn bị

1. Bật MFA cho root, cất phương thức khôi phục an toàn. Trong IAM Identity Center tạo user quản trị có MFA, gán quyền quản trị và quyền chỉ đọc qua hai permission set. Cấu hình profile tương ứng bên dưới. Profile chỉ đọc cần đọc state S3 và thông tin Budgets.
2. Rà Billing và Cost Explorer theo dịch vụ và region. Xử lý tài nguyên cũ sau khi xác nhận chủ sở hữu. Kiểm tra trail quản lý đã có để tránh ghi trùng tính phí. Xác nhận tài khoản có đúng public zone lab.lukeiscoder.com và chưa có OIDC provider GitHub dùng chung.
3. Dùng Terraform đúng phiên bản trong main.tf, Task, TFLint và Checkov. Điền github_sub_prefix theo hướng dẫn bên dưới, hộp thư nhận cảnh báo và ID public zone vào bản local. Đặt create_trail=true nếu cần tạo trail quản lý đa region đầu tiên. Log lưu 90 ngày. Ngân sách 15 USD/tháng chỉ cảnh báo, không tự dừng dịch vụ.

```bash
aws configure sso --profile vehub-admin
aws configure sso --profile vehub-readonly
aws sso login --profile vehub-readonly
aws sso login --profile vehub-admin
D=infra/terraform/bootstrap
umask 077
cp -n "$D/terraform.tfvars.example" "$D/terraform.tfvars"
```

## Lần đầu trên một máy duy nhất

Chỉ khi chưa có state hoặc bucket, tạm đổi tên backend.tf đã được Git quản lý để Terraform dùng local backend. Không commit khi file đang đổi tên. Sau khi điền biến, chạy lần lượt và dừng nếu có lỗi.

```bash
task tf:fmt
mv "$D/backend.tf" "$D/backend.tf.disabled"
task tf:init STACK=bootstrap
task tf:validate
task tf:plan STACK=bootstrap
```

Kiểm tra đúng tài khoản, đúng một import aws_route53_zone.lab, không tạo, thay thế hay xoá zone. Chỉ chấp nhận thay đổi tags_all và force_destroy=false trên zone. Nếu khác dự kiến hãy dừng. Block import chạy cùng apply. Đọc lại plan trước khi xác nhận.

```bash
AWS_PROFILE=vehub-admin terraform -chdir="$D" apply
AWS_PROFILE=vehub-admin terraform -chdir="$D" output -raw state_bucket
cp -n "$D/backend.hcl.example" "$D/backend.hcl"
```

Tên bucket có dạng vehub-tfstate- và 16 ký tự hex ngẫu nhiên, được lưu trong state. Điền tên bucket vừa xuất vào backend.hcl. Sao lưu state local ở nơi mã hoá, chặn mọi lần chạy đồng thời và kiểm tra key đích chưa chứa state khác.

```bash
mv "$D/backend.tf.disabled" "$D/backend.tf"
AWS_PROFILE=vehub-admin terraform -chdir="$D" init -migrate-state -backend-config=backend.hcl
task tf:plan STACK=bootstrap
AWS_PROFILE=vehub-readonly terraform -chdir="$D" output name_servers
dig +short NS lab.lukeiscoder.com
AWS_PROFILE=vehub-admin terraform -chdir="$D" output role_arns
```

Xác nhận sao chép khi Terraform hỏi. Plan phải không còn thay đổi. So sánh đủ bốn NS, bỏ qua thứ tự và dấu chấm cuối. Nếu khác, kiểm tra lại zone và thời gian cache DNS, không sửa DNS domain gốc. Trên máy khác, giữ nguyên backend.tf trong Git, tạo backend.hcl từ backend.hcl.example, điền bucket đã có, đăng nhập SSO rồi chạy AWS_PROFILE=vehub-readonly task tf:init STACK=bootstrap. Không khởi tạo lại bằng state trống.

## Kiểm tra GitHub và chi phí

Trong Settings → Secrets and variables → Actions → Variables, sao chép từng giá trị từ role_arns.

| Variable | Khoá output |
| --- | --- |
| AWS_PLAN_ROLE_ARN | gha-tf-plan |
| AWS_ECR_PUSH_ROLE_ARN | gha-ecr-push |
| AWS_TF_APPLY_ROLE_ARN | gha-tf-apply |

Tạo environment production, bắt buộc required reviewer, ngăn tự duyệt và chỉ cho main triển khai. Bảo vệ main và workflow. Chạy Actions → AWS OIDC check → Run workflow trên main. Bước STS chỉ in độ dài định danh. Role plan đọc được state chứa dữ liệu nhạy cảm. Không cấp token cho mã PR chưa tin cậy. Role apply có PowerUserAccess rộng ngoài IAM. Chỉ duyệt thay đổi đã kiểm tra và dành path /vehub/ cho role có boundary, ngoại trừ ba role CI được bảo vệ. Bootstrap do quản trị viên quản lý.

Trong Billing → Cost allocation tags, bật tag project khi xuất hiện. Trong Budgets kiểm tra chi phí thực tế 5, 10, 15 USD và dự báo 15 USD, đúng người nhận. Dùng chức năng gửi thử nếu có. Nếu không có, kiểm chứng bằng thông báo thực khi vượt ngưỡng và ghi nhận chờ cho đến khi nhận thư. Kiểm tra spam. Nếu bật trail, kiểm tra trạng thái logging và log đến bucket riêng.

## Khôi phục khi lỗi

- SSO hết hạn thì đăng nhập lại đúng profile. OIDC bị từ chối thì kiểm tra repo, nhánh main, quyền id-token, biến và audience. Nếu provider GitHub đã tồn tại, dừng để quản trị viên đánh giá quyền sở hữu trước khi đưa vào state.
- Apply dở dang thì giữ state hiện hành, sửa nguyên nhân và xem lại plan. Không chạy import thủ công cho zone. Nếu migration gián đoạn, đối chiếu bản local và phiên bản S3 theo lineage và serial trong môi trường bảo mật. Chỉ thử lại migration khi đích trống và local là nguồn đúng. Nếu S3 đã đúng, dùng init -reconfigure -backend-config=backend.hcl trong thư mục stack. Không ghi đè khi hai bản phân kỳ.
- Với khoá còn sót, xác minh tiến trình giữ khoá đã dừng trước khi quản trị viên xử lý. Không bỏ khoá khi apply. Bucket giữ phiên bản cũ 30 ngày. Khi cần phục hồi, sao lưu bản hiện tại trước và kiểm tra plan sau phục hồi. Không destroy bootstrap, xoá zone, xoá bucket hoặc tắt trail để xử lý lỗi init.

### Not authorized to perform sts:AssumeRoleWithWebIdentity

1. Thay hai phần giữ chỗ bằng tên chủ sở hữu và repo. Lấy nguyên giá trị trả về làm `github_sub_prefix` trong `infra/terraform/bootstrap/terraform.tfvars`, bỏ biến cũ `github_repo`.

   ```bash
   gh api repos/<owner>/<repo>/actions/oidc/customization/sub -q .sub_claim_prefix
   ```

   Giá trị phải có dạng `repo:<owner>@<owner_id>/<repo>@<repo_id>`. Nếu thiếu ID, kiểm tra cấu hình immutable subject của repo trước khi tiếp tục.

2. Tìm lần gọi STS bị từ chối trong CloudTrail ở region xử lý yêu cầu. Kiểm tra thêm us-east-1 nếu dùng STS global endpoint.

   ```bash
   aws cloudtrail lookup-events --profile vehub-readonly --region ap-southeast-1 \
     --lookup-attributes AttributeKey=EventName,AttributeValue=AssumeRoleWithWebIdentity \
     --query 'Events[].CloudTrailEvent' --output json |
     jq '.[] | fromjson | {eventTime, errorCode, role: .requestParameters.roleArn, principal: .userIdentity.principalId, sub: .responseElements.subjectFromWebIdentityToken}'
   ```

3. Đối chiếu thời điểm, role và subject trong `principal` hoặc `sub` với [bảng trust](CICD.md). Sự kiện bị từ chối có thể thiếu `sub`. Kiểm tra hậu tố theo trigger và environment, giữ nguyên `StringEquals`. Không in JWT.
4. Với thay đổi này, kiểm tra `task tf:plan STACK=bootstrap` chỉ sửa `assume_role_policy` của ba role. Sau khi quản trị viên áp dụng, chạy lại AWS OIDC check trên main.
