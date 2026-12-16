import { LockOutlined } from '@ant-design/icons';
import { Alert, Button, Card, Form, Input, Typography } from 'antd';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router-dom';
import { PageHeader } from '../../../../components/common/PageHeader';
import { firstAuthorizedPath } from '../../authorization';
import { useAuth } from '../../hooks/useAuth';

interface ChangePasswordFormValues {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

export function ChangePasswordPage() {
  const { t } = useTranslation();
  const { user, changePassword } = useAuth();
  const navigate = useNavigate();
  const [form] = Form.useForm<ChangePasswordFormValues>();
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(values: ChangePasswordFormValues) {
    setSubmitting(true);
    try {
      await changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      });
      form.resetFields();
      const target = firstAuthorizedPath({ ...user!, mustChangePassword: false });
      navigate(target, { replace: true });
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div style={{ display: 'grid', gap: 16, maxWidth: 560 }}>
      <PageHeader
        variant="operations"
        title={t('auth.changePassword.title')}
        subtitle={t('auth.changePassword.subtitle')}
        breadcrumb={[t('auth.changePassword.title')]}
      />

      {user?.mustChangePassword ? (
        <Alert
          type="warning"
          showIcon
          message={t('auth.changePassword.forcedTitle')}
          description={t('auth.changePassword.forcedDescription')}
        />
      ) : null}

      <Card className="panel-card">
        <Form form={form} layout="vertical" onFinish={handleSubmit}>
          <Form.Item
            label={t('auth.changePassword.currentPassword')}
            name="currentPassword"
            rules={[{ required: true, message: t('auth.changePassword.currentPasswordRequired') }]}
          >
            <Input.Password prefix={<LockOutlined />} autoComplete="current-password" />
          </Form.Item>

          <Form.Item
            label={t('auth.changePassword.newPassword')}
            name="newPassword"
            extra={t('auth.changePassword.policyHint')}
            rules={[
              { required: true, message: t('auth.changePassword.newPasswordRequired') },
              { min: 12, message: t('auth.changePassword.minLength') },
            ]}
          >
            <Input.Password prefix={<LockOutlined />} autoComplete="new-password" />
          </Form.Item>

          <Form.Item
            label={t('auth.changePassword.confirmPassword')}
            name="confirmPassword"
            dependencies={['newPassword']}
            rules={[
              { required: true, message: t('auth.changePassword.confirmPasswordRequired') },
              ({ getFieldValue }) => ({
                validator(_, value) {
                  if (!value || getFieldValue('newPassword') === value) {
                    return Promise.resolve();
                  }
                  return Promise.reject(new Error(t('auth.changePassword.mismatch')));
                },
              }),
            ]}
          >
            <Input.Password prefix={<LockOutlined />} autoComplete="new-password" />
          </Form.Item>

          <Typography.Paragraph type="secondary">
            {t('auth.changePassword.sessionNotice')}
          </Typography.Paragraph>

          <Button type="primary" htmlType="submit" loading={submitting}>
            {t('auth.changePassword.submit')}
          </Button>
        </Form>
      </Card>
    </div>
  );
}
