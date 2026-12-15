import {
  CalendarOutlined,
  CheckCircleOutlined,
  EnvironmentOutlined,
  LeftOutlined,
  PhoneOutlined,
  PlayCircleOutlined,
  SafetyCertificateOutlined,
  StopOutlined,
  WalletOutlined,
} from '@ant-design/icons';
import {
  Avatar,
  Button,
  Card,
  Popconfirm,
  Progress,
  Space,
  Typography,
} from 'antd';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router-dom';
import { PageHeader } from '../../../../components/common/PageHeader';
import { QueryState } from '../../../../components/common/QueryState';
import {
  PERMISSIONS,
  canViewCustomerBalance,
  canViewOrderFinancials,
  hasPermission,
  useAuth,
} from '../../../auth';
import { SummaryCard } from '../../../../components/common/SummaryCard';
import { ActiveStatusTag } from '../../../../components/common/StatusTag';
import {
  formatCurrency,
  toNumber,
} from '../../../../lib/format';
import { newestFirst } from '../../../../lib/tableSorting';
import {
  useCustomer,
  useCustomerDebtStatement,
  useDeactivateCustomer,
  useReactivateCustomer,
} from '../../hooks/useCustomerQueries';
import { useSalesOrders } from '../../../../features/sales';
import { CustomerDebtStatementCard } from './components/CustomerDebtStatementCard';
import { CustomerSalesOrderHistoryCard } from './components/CustomerSalesOrderHistoryCard';
import styles from './CustomerDetailPage.module.css';

export function CustomerDetailPage() {
  const { t } = useTranslation();
  const { user } = useAuth();
  const canChangeCustomerStatus = hasPermission(user, PERMISSIONS.CUSTOMER_DEACTIVATE);
  const canViewDebt = hasPermission(user, PERMISSIONS.DEBT_VIEW);
  const showCustomerFinancials = canViewCustomerBalance(user);
  const canViewOrders = hasPermission(user, PERMISSIONS.SALES_ORDER_VIEW);
  const showOrderFinancials = canViewOrderFinancials(user);
  const { customerId } = useParams();
  const navigate = useNavigate();
  const numericCustomerId = Number(customerId);
  const hasValidCustomerId = Number.isInteger(numericCustomerId) && numericCustomerId > 0;
  const customerQuery = useCustomer(numericCustomerId, { enabled: hasValidCustomerId });
  const salesOrdersQuery = useSalesOrders({
    customerId: numericCustomerId,
    enabled: canViewOrders && hasValidCustomerId,
  });
  const deactivateCustomer = useDeactivateCustomer();
  const reactivateCustomer = useReactivateCustomer();
  const debtStatementQuery = useCustomerDebtStatement(numericCustomerId, {
    enabled: canViewDebt && hasValidCustomerId,
  });

  const customer = customerQuery.data;
  const orderHistory = newestFirst(salesOrdersQuery.data ?? []);
  const debt = toNumber(customer?.debtBalance);
  const creditLimit = toNumber(customer?.creditLimit);
  const availableCredit = Math.max(creditLimit - debt, 0);
  const creditUsage = creditLimit > 0 ? Math.round((debt / creditLimit) * 100) : 0;

  return (
    <div className={styles.page}>
      <PageHeader
        variant="people"
        title={customer?.name || t('customers.detail.titleFallback')}
        subtitle={t('customers.detail.subtitle')}
        breadcrumb={[t('app.navigation.customers'), customer?.name || t('customers.detail.breadcrumbDetail')]}
        extra={
          <Space wrap className={styles.headerActions}>
            <Button icon={<LeftOutlined />} onClick={() => navigate('/customers')}>
              {t('customers.detail.back')}
            </Button>
            {canChangeCustomerStatus && customer ? (
              customer.active ? (
                <Popconfirm
                  title={t('customers.deactivate.title')}
                  description={t('customers.deactivate.description')}
                  okText={t('customers.action.deactivate')}
                  okButtonProps={{ danger: true }}
                  onConfirm={() => deactivateCustomer.mutate(customer.id)}
                >
                  <Button
                    danger
                    icon={<StopOutlined />}
                    loading={deactivateCustomer.isPending}
                  >
                    {t('customers.action.deactivate')}
                  </Button>
                </Popconfirm>
              ) : (
                <Button
                  icon={<PlayCircleOutlined />}
                  loading={reactivateCustomer.isPending}
                  onClick={() => reactivateCustomer.mutate(customer.id)}
                >
                  {t('customers.action.reactivate')}
                </Button>
              )
            ) : null}
          </Space>
        }
      />

      <QueryState
        isLoading={
          customerQuery.isLoading ||
          (canViewDebt && debtStatementQuery.isLoading) ||
          (canViewOrders && salesOrdersQuery.isLoading)
        }
        isError={
          customerQuery.isError ||
          (canViewDebt && debtStatementQuery.isError) ||
          (canViewOrders && salesOrdersQuery.isError)
        }
        error={
          customerQuery.error ||
          (canViewDebt ? debtStatementQuery.error : null) ||
          (canViewOrders ? salesOrdersQuery.error : null)
        }
        hasData={Boolean(customer)}
        emptyTitle={t('customers.detail.notFoundTitle')}
        emptyDescription={t('customers.detail.notFoundDescription')}
        emptyAction={<Button onClick={() => navigate('/customers')}>{t('customers.detail.backToCustomers')}</Button>}
        onRetry={() => {
          void Promise.all([
            customerQuery.refetch(),
            canViewDebt ? debtStatementQuery.refetch() : Promise.resolve(),
            canViewOrders ? salesOrdersQuery.refetch() : Promise.resolve(),
          ]);
        }}
      >
        {customer ? (
          <div className={styles.contentStack}>
            <Card className={`panel-card ${styles.profileCard}`}>
              <div className={styles.profileMain}>
                <Avatar className={styles.profileAvatar} size={64}>
                  {customer.name.slice(0, 2).toUpperCase()}
                </Avatar>
                <div className={styles.profileCopy}>
                  <div className={styles.profileTitleRow}>
                    <Typography.Title level={2}>{customer.name}</Typography.Title>
                    <ActiveStatusTag active={customer.active} />
                  </div>
                  <Space wrap size={[20, 6]} className={styles.profileMeta}>
                    <span><PhoneOutlined /> {customer.phone || '--'}</span>
                    <span><EnvironmentOutlined /> {customer.address || '--'}</span>
                  </Space>
                </div>
              </div>
              {showCustomerFinancials ? (
                <div className={styles.creditPanel}>
                  <div>
                    <Typography.Text>{t('customers.detail.creditUtilization')}</Typography.Text>
                    <Typography.Text strong>
                      {creditLimit > 0 ? `${creditUsage}%` : t('customers.detail.noCreditLimit')}
                    </Typography.Text>
                  </div>
                  <Progress
                    percent={Math.min(creditUsage, 100)}
                    showInfo={false}
                    status={creditUsage >= 100 ? 'exception' : creditUsage >= 80 ? 'normal' : 'success'}
                  />
                  <Typography.Text type="secondary">
                    {t('customers.detail.creditUsed', { debt: formatCurrency(debt), limit: formatCurrency(creditLimit) })}
                  </Typography.Text>
                </div>
              ) : null}
            </Card>

            <div className={styles.metricsGrid}>
              {showCustomerFinancials ? (
                <SummaryCard
                  title={t('customers.detail.currentDebt')}
                  value={formatCurrency(debt)}
                  note={debt > 0 ? t('customers.detail.outstandingReceivableBalance') : t('customers.detail.balanceClear')}
                  icon={<WalletOutlined />}
                  variant={debt > 0 ? 'red' : 'green'}
                  visual="dashboard"
                />
              ) : null}
              <SummaryCard
                title={t('customers.detail.creditLimit')}
                value={formatCurrency(creditLimit)}
                note={t('customers.detail.approvedCreditExposure')}
                icon={<SafetyCertificateOutlined />}
                variant="blue"
                visual="dashboard"
              />
              {showCustomerFinancials ? (
                <SummaryCard
                  title={t('customers.detail.availableCredit')}
                  value={formatCurrency(availableCredit)}
                  note={t('customers.detail.remainingCredit')}
                  icon={<CheckCircleOutlined />}
                  variant="green"
                  visual="dashboard"
                />
              ) : null}
              <SummaryCard
                title={t('customers.detail.paymentTerm')}
                value={t('customers.paymentTermDays', { count: customer.paymentTermDays })}
                note={t('customers.detail.settlementPeriod')}
                icon={<CalendarOutlined />}
                variant="orange"
                visual="dashboard"
              />
            </div>

            {canViewDebt ? (
              <CustomerDebtStatementCard transactions={newestFirst(debtStatementQuery.data ?? [])} />
            ) : null}

            {canViewOrders ? (
              <CustomerSalesOrderHistoryCard
                orders={orderHistory}
                showFinancials={showOrderFinancials}
              />
            ) : null}
          </div>
        ) : null}
      </QueryState>

    </div>
  );
}