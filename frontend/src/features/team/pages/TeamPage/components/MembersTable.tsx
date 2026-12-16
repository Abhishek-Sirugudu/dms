import {
  CheckCircleOutlined,
  EditOutlined,
  KeyOutlined,
  PlusOutlined,
  StopOutlined,
  UserOutlined,
} from '@ant-design/icons';
import {
  Avatar,
  Button,
  Card,
  Popconfirm,
  Space,
  Table,
  Tag,
  Tooltip,
  Typography,
} from 'antd';
import { useTranslation } from 'react-i18next';
import { QueryState } from '../../../../../components/common/QueryState';
import { ActiveStatusTag } from '../../../../../components/common/StatusTag';
import { roleLabel } from '../../../../../lib/roleDisplay';
import { compareBoolean, compareNumber, compareText, TABLE_SORT_DIRECTIONS, TABLE_SORTER_TOOLTIP } from '../../../../../lib/tableSorting';
import type { TeamMember } from '../../../types/team.types';
import styles from '../TeamPage.module.css';

interface MembersTableProps {
  members: TeamMember[];
  isLoading: boolean;
  isError: boolean;
  error: unknown;
  isDeactivating: boolean;
  deactivatingMemberId?: number;
  isReactivating: boolean;
  reactivatingMemberId?: number;
  isResettingPassword?: boolean;
  resettingMemberId?: number;
  onCreate: () => void;
  onEdit: (member: TeamMember) => void;
  onResetPassword: (member: TeamMember) => void;
  onDeactivate: (memberId: number) => void;
  onReactivate: (member: TeamMember) => void;
  onRetry: () => void;
}

export function MembersTable({
  members,
  isLoading,
  isError,
  error,
  isDeactivating,
  deactivatingMemberId,
  isReactivating,
  reactivatingMemberId,
  isResettingPassword,
  resettingMemberId,
  onCreate,
  onEdit,
  onResetPassword,
  onDeactivate,
  onReactivate,
  onRetry,
}: MembersTableProps) {
  const { t } = useTranslation();

  return (
    <Card className={`panel-card workspace-surface ${styles.tableCard}`}>
      <div className={styles.cardToolbar}>
        <div>
          <Typography.Text strong>{t('team.members.title')}</Typography.Text>
          <Typography.Text type="secondary">{t('team.members.subtitle')}</Typography.Text>
        </div>
        <Button type="primary" icon={<PlusOutlined />} onClick={onCreate}>
          {t('team.members.new')}
        </Button>
      </div>

      <QueryState
        isLoading={isLoading}
        isError={isError}
        error={error}
        hasData={members.length > 0}
        emptyTitle={t('team.members.emptyTitle')}
        emptyDescription={t('team.members.emptyDescription')}
        emptyAction={<Button type="primary" onClick={onCreate}>{t('team.members.new')}</Button>}
        onRetry={onRetry}
      >
        <Table
          rowKey="id"
          dataSource={members}
          scroll={{ x: 980 }}
          sortDirections={TABLE_SORT_DIRECTIONS}
          showSorterTooltip={TABLE_SORTER_TOOLTIP}
          columns={[
            {
              title: t('team.members.column.member'),
              fixed: 'left',
              width: 280,
              sorter: (first, second) => compareText(first.fullName || first.username, second.fullName || second.username),
              render: (_, record) => (
                <div className={styles.memberCell}>
                  <Avatar icon={<UserOutlined />} />
                  <div>
                    <Typography.Text strong>{record.fullName}</Typography.Text>
                    <Typography.Text type="secondary">@{record.username}</Typography.Text>
                  </div>
                </div>
              ),
            },
            {
              title: t('team.members.column.roles'),
              width: 260,
              sorter: (first, second) => compareText(first.roles.join(','), second.roles.join(',')),
              render: (_, record) => (
                <Space size={[6, 6]} wrap>
                  {record.roles.map((role) => (
                    <Tag key={role}>
                      {roleLabel(role, t)}
                    </Tag>
                  ))}
                </Space>
              ),
            },
            {
              title: t('team.members.column.permissions'),
              width: 320,
              sorter: (first, second) => compareNumber(first.permissions.length, second.permissions.length),
              render: (_, record) => (
                <Typography.Text type="secondary">
                  {t('common.permissionsCount', { count: record.permissions.length })}
                </Typography.Text>
              ),
            },
            {
              title: t('common.status'),
              width: 130,
              sorter: (first, second) => compareBoolean(first.active, second.active),
              render: (_, record) => <ActiveStatusTag active={record.active} />,
            },
            {
              title: t('common.actions'),
              fixed: 'right',
              width: 150,
              render: (_, record) => (!record.manageable ? (
                <Typography.Text type="secondary">{t('common.protected')}</Typography.Text>
              ) : (
                <Space size={4}>
                  <Tooltip title={t('team.members.editAccess')}>
                    <Button
                      type="text"
                      icon={<EditOutlined />}
                      aria-label={`${t('team.members.editAccess')} ${record.username}`}
                      onClick={() => onEdit(record)}
                    />
                  </Tooltip>
                  <Popconfirm
                    title={t('team.members.resetPasswordTitle')}
                    description={t('team.members.resetPasswordDescription', { username: record.username })}
                    okText={t('team.members.resetPasswordConfirm')}
                    onConfirm={() => onResetPassword(record)}
                  >
                    <Tooltip title={t('team.members.resetPassword')}>
                      <Button
                        type="text"
                        icon={<KeyOutlined />}
                        loading={Boolean(isResettingPassword) && resettingMemberId === record.id}
                        aria-label={`${t('team.members.resetPassword')} ${record.username}`}
                      />
                    </Tooltip>
                  </Popconfirm>
                  {record.active ? (
                    <Popconfirm
                      title={t('team.members.deactivateTitle')}
                      description={t('team.members.deactivateDescription')}
                      okText={t('team.members.deactivate')}
                      okButtonProps={{ danger: true }}
                      onConfirm={() => onDeactivate(record.id)}
                    >
                      <Tooltip title={t('team.members.deactivate')}>
                        <Button
                          danger
                          type="text"
                          icon={<StopOutlined />}
                          loading={isDeactivating && deactivatingMemberId === record.id}
                          aria-label={`${t('team.members.deactivate')} ${record.username}`}
                        />
                      </Tooltip>
                    </Popconfirm>
                  ) : (
                    <Popconfirm
                      title={t('team.members.reactivateTitle')}
                      description={t('team.members.reactivateDescription')}
                      okText={t('team.members.reactivate')}
                      onConfirm={() => onReactivate(record)}
                    >
                      <Tooltip title={t('team.members.reactivate')}>
                        <Button
                          type="text"
                          icon={<CheckCircleOutlined />}
                          loading={isReactivating && reactivatingMemberId === record.id}
                          aria-label={`${t('team.members.reactivate')} ${record.username}`}
                        />
                      </Tooltip>
                    </Popconfirm>
                  )}
                </Space>
              )),
            },
          ]}
        />
      </QueryState>
    </Card>
  );
}
