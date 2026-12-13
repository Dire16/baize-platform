<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Top Header + Underline Tabs (DESIGN.md Crisp Enterprise Precision) -->
    <div class="bz-surface px-5 pt-4 pb-0 shrink-0">
      <div class="flex flex-wrap items-center justify-between gap-3 pb-3">
        <div class="flex items-center gap-3">
          <h2 class="text-[16px] font-semibold text-slate-900 tracking-[-0.015em]">系统管理</h2>
        </div>
        <div class="flex items-center gap-2">
          <button v-if="activeTab!=='models'" type="button" class="bz-btn-secondary h-8 px-3 text-[12px]" :disabled="loading" @click="reloadAll">
            刷新数据
          </button>
          <button v-if="activeTab === 'users'" type="button" class="bz-btn-primary h-8 px-3.5 text-[12px]" @click="openCreateUser">
            + 新建用户
          </button>
          <button v-else-if="activeTab === 'roles'" type="button" class="bz-btn-primary h-8 px-3.5 text-[12px]" @click="openCreateRole">
            + 新建角色
          </button>
          <button v-else-if="activeTab === 'departments'" type="button" class="bz-btn-primary h-8 px-3.5 text-[12px]" @click="openCreateDept(null)">
            + 新建部门
          </button>
          <button v-else-if="activeTab==='domains'" type="button" class="bz-btn-primary h-8 px-3.5 text-[12px]" @click="openCreateDomain">
            + 新建行业域
          </button>
        </div>
      </div>

      <div class="flex items-center gap-6 border-t border-slate-100 overflow-x-auto overflow-y-hidden">
        <button type="button" class="bz-tab-btn" :class="{ active: activeTab === 'users' }" @click="switchTab('users')">
          <span>用户管理</span>
          <span class="bz-tag tabular text-[10.5px]">{{ users.length }}</span>
        </button>
        <button type="button" class="bz-tab-btn" :class="{ active: activeTab === 'roles' }" @click="switchTab('roles')">
          <span>角色管理</span>
          <span class="bz-tag tabular text-[10.5px]">{{ roles.length }}</span>
        </button>
        <button type="button" class="bz-tab-btn" :class="{ active: activeTab === 'departments' }" @click="switchTab('departments')">
          <span>部门管理</span>
          <span class="bz-tag tabular text-[10.5px]">{{ deptFlat.length }}</span>
        </button>
        <button type="button" class="bz-tab-btn" :class="{ active: activeTab === 'domains' }" @click="switchTab('domains')">
          <span>行业域管理</span>
          <span class="bz-tag tabular text-[10.5px]">{{ domains.length }}</span>
        </button>
        <button v-if="auth.currentUser?.roleCodes?.includes('CONFIG_ADMIN')||auth.currentUser?.roleCode==='CONFIG_ADMIN'"
          type="button" class="bz-tab-btn" :class="{active:activeTab==='models'}" @click="switchTab('models')">模型服务</button>
      </div>
    </div>

    <!-- =================================================================
         TAB 1: 用户管理（左侧可折叠组织架构树 + 右侧用户台账）
         ================================================================= -->
    <div v-if="activeTab === 'users'" class="flex-1 min-h-0 grid grid-cols-1 lg:grid-cols-12 gap-3">
      <!-- Left Interactive Org Architecture Tree -->
      <div class="lg:col-span-3 bz-surface p-3 flex flex-col min-h-0">
        <div class="flex items-center justify-between px-1 pb-2 border-b border-slate-100 shrink-0 gap-1">
          <span class="text-[12.5px] font-semibold text-slate-800">组织架构树</span>
          <div class="flex items-center gap-1">
            <button type="button" class="bz-btn-ghost h-6 px-1.5 text-[11px]" @click="expandAllUserTree">展开</button>
            <button type="button" class="bz-btn-ghost h-6 px-1.5 text-[11px]" @click="collapseUserTree">折叠</button>
          </div>
        </div>

        <div class="pt-2 pb-2 shrink-0">
          <input
            v-model="userTreeKeyword"
            type="text"
            placeholder="过滤部门名称或编码..."
            class="bz-input w-full h-8 px-2.5 text-[12px]"
          />
        </div>

        <div class="space-y-0.5 overflow-y-auto flex-1 pr-0.5">
          <button
            type="button"
            class="w-full px-2.5 py-2 rounded-lg text-left text-[12.5px] flex items-center justify-between transition"
            :class="!userFilter.deptCode ? 'bg-[#EFF6FF] text-blue-700 font-semibold border border-[#BFDBFE]' : 'text-slate-700 hover:bg-slate-50 border border-transparent'"
            @click="selectFilterDept('')"
          >
            <span class="flex items-center gap-2">
              <span class="w-5 h-5 rounded-md bg-blue-50 text-blue-700 border border-blue-200/80 flex items-center justify-center shrink-0">
                <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.9">
                  <path stroke-linecap="round" stroke-linejoin="round" d="M4 6h16M4 12h16M4 18h16" />
                </svg>
              </span>
              <span>全部组织人员</span>
            </span>
            <span class="text-[11px] tabular text-slate-500">{{ totalUsersCount }}</span>
          </button>

          <div v-if="filteredUserDeptTree.length === 0" class="py-6 text-center text-[12px] text-slate-400">
            未匹配到部门节点
          </div>

          <OrgTreeBranch
            v-for="root in filteredUserDeptTree"
            :key="root.deptCode"
            :node="root"
            mode="filter"
            :expanded-codes="effectiveUserTreeExpanded"
            :selected-code="userFilter.deptCode"
            @toggle-expand="toggleExpandSet(userTreeExpanded, $event)"
            @select="selectFilterDept"
          />
        </div>
      </div>

      <!-- Right User Table -->
      <div class="lg:col-span-9 bz-surface flex flex-col min-h-0 overflow-hidden">
        <!-- Toolbar -->
        <div class="p-3.5 border-b border-slate-200 flex flex-wrap items-center gap-2 shrink-0">
          <input
            v-model="userFilter.keyword"
            type="text"
            placeholder="搜索姓名、登录账号、岗位、手机号..."
            class="bz-input h-8 px-3 text-[12.5px] w-full sm:w-64"
            @keyup.enter="loadUsers"
          />
          <select v-model="userFilter.roleCode" class="bz-input h-8 px-2.5 text-[12px]" @change="loadUsers">
            <option value="">全部角色</option>
            <option v-for="r in roles" :key="r.roleCode" :value="r.roleCode">{{ r.roleName }}</option>
          </select>
          <select v-model="userFilter.status" class="bz-input h-8 px-2.5 text-[12px]" @change="loadUsers">
            <option value="ALL">全部状态</option>
            <option value="ACTIVE">仅启用</option>
            <option value="DISABLED">仅禁用</option>
          </select>
          <button type="button" class="bz-btn-secondary h-8 px-3 text-[12px]" @click="loadUsers">查询</button>
          <span v-if="userFilter.deptCode" class="bz-tag bz-tag-accent">
            当前部门：{{ auth.deptLabelMap[userFilter.deptCode] || userFilter.deptCode }}
            <button type="button" class="ml-1 hover:text-blue-900" @click="selectFilterDept('')">✕</button>
          </span>
          <span class="ml-auto text-[11.5px] text-slate-500 tabular">共 {{ users.length }} 名用户</span>
        </div>

        <!-- Table -->
        <div class="flex-1 overflow-auto">
          <table class="w-full text-left border-collapse">
            <thead class="bg-[#F8FAFC] sticky top-0 z-10 border-b border-slate-200 text-[11.5px] font-semibold text-slate-500">
              <tr>
                <th class="py-2.5 px-4">员工 / 登录账号</th>
                <th class="py-2.5 px-3">所属部门与岗位</th>
                <th class="py-2.5 px-3">绑定角色</th>
                <th class="py-2.5 px-3">ABAC 数据域</th>
                <th class="py-2.5 px-3">状态</th>
                <th class="py-2.5 px-4 text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100 text-[12.5px]">
              <tr v-if="users.length === 0">
                <td colspan="6" class="py-10 text-center text-slate-400">当前筛选条件下暂无员工账号</td>
              </tr>
              <tr v-for="u in users" :key="u.userCode" class="hover:bg-[#F8FAFC] transition">
                <td class="py-3 px-4">
                  <div class="flex items-center gap-2.5">
                    <div class="w-8 h-8 rounded-lg bg-slate-100 border border-slate-200 text-slate-700 font-semibold text-[12px] flex items-center justify-center shrink-0">
                      {{ u.avatarBadge || u.displayName.slice(0, 1) }}
                    </div>
                    <div class="min-w-0">
                      <div class="flex items-center gap-1.5">
                        <span class="font-semibold text-slate-900">{{ u.displayName }}</span>
                        <span v-if="u.isDemoPreset" class="bz-tag bz-tag-accent text-[10px]">演示预设</span>
                      </div>
                      <div class="text-[11.5px] text-slate-500 font-mono">@{{ u.username }} · {{ u.userCode }}</div>
                    </div>
                  </div>
                </td>
                <td class="py-3 px-3">
                  <div class="font-medium text-slate-800">{{ u.depotName }}</div>
                  <div class="text-[11.5px] text-slate-500">{{ u.companyName }} · {{ u.jobTitle }}</div>
                </td>
                <td class="py-3 px-3">
                  <div class="flex flex-wrap gap-1">
                    <span v-for="(rn, idx) in u.roleNames" :key="rn" class="bz-tag" :class="idx === 0 ? 'bz-tag-accent' : ''">
                      {{ rn }}
                    </span>
                  </div>
                </td>
                <td class="py-3 px-3">
                  <div class="text-[12px] text-slate-700">
                    {{ formatDepotScope(u.allowedDepotIds) }}
                  </div>
                  <div class="text-[11px] text-slate-400">
                    {{ u.inheritRolePolicy ? '继承角色模板' : '独立覆写策略' }}
                    <span v-if="u.tempGrants?.length"> · 临授 {{ u.tempGrants.length }}</span>
                  </div>
                </td>
                <td class="py-3 px-3">
                  <span v-if="u.locked" class="bz-tag bz-tag-status-danger">已锁定</span>
                  <span v-else-if="u.status === 'ACTIVE'" class="bz-tag bz-tag-status-ok">启用</span>
                  <span v-else class="bz-tag">已禁用</span>
                </td>
                <td class="py-3 px-4 text-right whitespace-nowrap">
                  <div class="inline-flex items-center gap-1">
                    <button type="button" class="bz-btn-ghost h-7 px-2 text-[11.5px]" @click="openPermSnapshot(u)">
                      权限
                    </button>
                    <button type="button" class="bz-btn-ghost h-7 px-2 text-[11.5px]" @click="openEditUser(u)">
                      编辑
                    </button>
                    <button type="button" class="bz-btn-ghost h-7 px-2 text-[11.5px]" @click="openResetPwd(u)">
                      重置密码
                    </button>
                    <button
                      type="button"
                      class="bz-btn-ghost h-7 px-2 text-[11.5px]"
                      :class="u.status === 'ACTIVE' ? 'text-amber-700' : 'text-emerald-700'"
                      :disabled="u.userCode === auth.currentUser?.userCode"
                      @click="toggleUserStatus(u)"
                    >
                      {{ u.status === 'ACTIVE' ? '禁用' : '启用' }}
                    </button>
                    <button
                      v-if="!u.isDemoPreset && u.userCode !== auth.currentUser?.userCode"
                      type="button"
                      class="bz-btn-ghost h-7 px-2 text-[11.5px] text-rose-700"
                      @click="confirmDeleteUser(u)"
                    >
                      删除
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <!-- =================================================================
         TAB 2: 角色管理（RBAC 四维默认权限模板）
         ================================================================= -->
    <div v-else-if="activeTab === 'roles'" class="flex-1 min-h-0 bz-surface flex flex-col overflow-hidden">
      <div class="p-3.5 border-b border-slate-200 flex flex-wrap items-center gap-2 shrink-0">
        <input
          v-model="roleKeyword"
          type="text"
          placeholder="搜索角色名称、编码或说明..."
          class="bz-input h-8 px-3 text-[12.5px] w-full sm:w-64"
        />
        <span class="ml-auto text-[11.5px] text-slate-500">
          角色变更后，所有开启「继承角色模板」的用户将实时同步生效
        </span>
      </div>

      <div class="flex-1 overflow-auto p-4 grid grid-cols-1 md:grid-cols-2 gap-3 content-start">
        <div
          v-for="r in filteredRoles"
          :key="r.roleCode"
          class="bz-card p-4 flex flex-col justify-between gap-3"
        >
          <div class="space-y-2.5">
            <div class="flex items-start justify-between gap-2">
              <div class="min-w-0">
                <div class="flex items-center gap-2 flex-wrap">
                  <span class="text-[14px] font-semibold text-slate-900">{{ r.roleName }}</span>
                  <code class="bz-tag font-mono text-[10.5px]">{{ r.roleCode }}</code>
                  <span v-if="r.isSystem" class="bz-tag text-[10.5px]">内置角色</span>
                  <span v-if="r.sodReadonly" class="bz-tag bz-tag-status-danger text-[10.5px]">SoD 监管只读</span>
                </div>
                <p class="text-[12px] text-slate-500 mt-1 line-clamp-2">{{ r.description || '暂无角色说明' }}</p>
              </div>
              <span class="bz-tag shrink-0" :class="r.status === 'ACTIVE' ? 'bz-tag-status-ok' : ''">
                {{ r.status === 'ACTIVE' ? '启用' : '停用' }}
              </span>
            </div>

            <div class="grid grid-cols-2 sm:grid-cols-4 gap-2 pt-1 text-[11.5px]">
              <div class="rounded-lg bg-[#F8FAFC] border border-slate-200/80 px-2.5 py-1.5">
                <div class="text-slate-400">可见菜单</div>
                <div class="font-semibold text-slate-800 tabular mt-0.5">{{ r.defaultMenus.length }} 项</div>
              </div>
              <div class="rounded-lg bg-[#F8FAFC] border border-slate-200/80 px-2.5 py-1.5">
                <div class="text-slate-400">行级模式</div>
                <div class="font-semibold text-slate-800 font-mono text-[11px] mt-0.5 truncate">{{ r.defaultRowScopeMode }}</div>
              </div>
              <div class="rounded-lg bg-[#F8FAFC] border border-slate-200/80 px-2.5 py-1.5">
                <div class="text-slate-400">知识库授权</div>
                <div class="font-semibold text-slate-800 tabular mt-0.5">
                  {{ r.defaultKbIds.includes('ALL') ? '全部' : `${r.defaultKbIds.length} 个` }}
                </div>
              </div>
              <div class="rounded-lg bg-[#F8FAFC] border border-slate-200/80 px-2.5 py-1.5">
                <div class="text-slate-400">写回 Action</div>
                <div class="font-semibold text-slate-800 tabular mt-0.5">
                  {{ r.defaultActions.includes('ALL') ? '全部' : `${r.defaultActions.length} 项` }}
                </div>
              </div>
            </div>
          </div>

          <div class="flex items-center justify-between pt-2.5 border-t border-slate-100 text-[12px]">
            <span class="text-slate-500">已绑定员工：<strong class="text-slate-800 tabular">{{ r.userCount }}</strong> 人</span>
            <div class="flex items-center gap-1.5">
              <button type="button" class="bz-btn-secondary h-7 px-3 text-[11.5px]" @click="openEditRole(r)">
                配置权限模板
              </button>
              <button
                v-if="!r.isSystem"
                type="button"
                class="bz-btn-danger h-7 px-2.5 text-[11.5px]"
                @click="confirmDeleteRole(r)"
              >
                删除
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- =================================================================
         TAB 3: 部门管理（完整交互式组织架构树：树形清单 + 架构图双视图）
         ================================================================= -->
    <div v-else-if="activeTab === 'departments'" class="flex-1 min-h-0 bz-surface flex flex-col overflow-hidden">
      <div class="p-3.5 border-b border-slate-200 flex flex-wrap items-center justify-between gap-2.5 shrink-0">
        <div class="flex flex-wrap items-center gap-2">
          <div class="bz-segmented text-[12px]">
            <button
              type="button"
              class="bz-seg-btn px-3 py-1"
              :class="{ active: deptViewMode === 'tree' }"
              @click="deptViewMode = 'tree'"
            >
              组织架构树
            </button>
            <button
              type="button"
              class="bz-seg-btn px-3 py-1"
              :class="{ active: deptViewMode === 'chart' }"
              @click="deptViewMode = 'chart'"
            >
              架构图视图
            </button>
          </div>
          <input
            v-if="deptViewMode === 'tree'"
            v-model="deptKeyword"
            type="text"
            placeholder="搜索部门名称、编码或负责人..."
            class="bz-input h-8 px-3 text-[12px] w-56"
          />
          <button type="button" class="bz-btn-secondary h-8 px-2.5 text-[11.5px]" @click="expandAllDeptTree">
            展开全部
          </button>
          <button type="button" class="bz-btn-secondary h-8 px-2.5 text-[11.5px]" @click="collapseDeptTree">
            折叠下级
          </button>
        </div>

        <div class="text-[11.5px] text-slate-500 flex items-center gap-2">
          <span>授权上级单位自动覆盖下级场站/部门</span>
          <span class="bz-tag tabular">共 {{ deptFlat.length }} 个节点</span>
        </div>
      </div>

      <!-- View 1: Collapsible Enterprise Org Tree List -->
      <div v-if="deptViewMode === 'tree'" class="flex-1 overflow-auto p-4 space-y-1.5">
        <div v-if="filteredManageDeptTree.length === 0" class="py-12 text-center text-[12.5px] text-slate-400">
          未匹配到组织架构节点
        </div>
        <OrgTreeBranch
          v-for="root in filteredManageDeptTree"
          :key="root.deptCode"
          :node="root"
          mode="manage"
          :expanded-codes="effectiveDeptTreeExpanded"
          :selected-code="selectedManageDeptCode"
          @toggle-expand="toggleExpandSet(deptTreeExpanded, $event)"
          @select="selectedManageDeptCode = $event"
          @add-child="openCreateDept"
          @edit="openEditDept"
          @delete="confirmDeleteDept"
        />
      </div>

      <!-- View 2: Visual Top-Down Organization Architecture Chart -->
      <div v-else class="flex-1 overflow-auto bg-[#F8FAFC] p-6">
        <div class="min-w-max flex justify-center gap-8 pb-6">
          <OrgChartNode
            v-for="root in deptTree"
            :key="root.deptCode"
            :node="root"
            :expanded-codes="deptTreeExpanded"
            @toggle-expand="toggleExpandSet(deptTreeExpanded, $event)"
            @add-child="openCreateDept"
            @edit="openEditDept"
            @delete="confirmDeleteDept"
          />
        </div>
      </div>
    </div>

    <!-- =================================================================
         TAB 4: 行业域管理（驱动元本体、沙盘策略与萃取工作台动态分类）
         ================================================================= -->
    <ModelSettings v-else-if="activeTab==='models'" ref="modelSettings"/>
    <div v-else class="flex-1 min-h-0 bz-surface flex flex-col overflow-hidden">
      <div class="p-3.5 border-b border-slate-200 flex flex-wrap items-center gap-2 shrink-0">
        <input
          v-model.trim="domainKeyword"
          type="text"
          placeholder="搜索行业域名称、编码或说明..."
          class="bz-input h-8 px-3 text-[12.5px] w-full sm:w-64"
        />
        <select v-model="domainStatusFilter" class="bz-input h-8 px-2.5 text-[12px]">
          <option value="ALL">全部状态</option>
          <option value="ACTIVE">仅启用</option>
          <option value="DISABLED">仅停用</option>
        </select>
        <span class="ml-auto text-[11.5px] text-slate-500 tabular">共 {{ filteredDomains.length }} 个行业域</span>
      </div>

      <div class="flex-1 overflow-auto">
        <table class="w-full text-left border-collapse">
          <thead class="bg-[#F8FAFC] sticky top-0 z-10 border-b border-slate-200 text-[11.5px] font-semibold text-slate-500 whitespace-nowrap">
            <tr>
              <th class="py-2.5 px-4">行业域</th>
              <th class="py-2.5 px-3">业务说明</th>
              <th class="py-2.5 px-3 w-[84px] text-right">排序</th>
              <th class="py-2.5 px-3 w-[124px] text-right">引用统计</th>
              <th class="py-2.5 px-3 w-[88px]">状态</th>
              <th class="py-2.5 px-4 w-[168px] text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100 text-[12.5px]">
            <tr v-if="filteredDomains.length === 0">
              <td colspan="6" class="py-12 text-center text-slate-400">暂无匹配的行业域配置</td>
            </tr>
            <tr v-for="d in filteredDomains" :key="d.domainCode" class="hover:bg-[#F8FAFC] transition">
              <td class="py-3 px-4 max-w-[240px]">
                <div class="flex items-center gap-2 min-w-0">
                  <span class="font-semibold text-slate-900 truncate">{{ d.domainName }}</span>
                  <span v-if="d.isSystem" class="bz-tag text-[10px] shrink-0">内置</span>
                </div>
                <div class="text-[11px] font-mono text-slate-400 mt-0.5 truncate">{{ d.domainCode }}</div>
              </td>
              <td class="py-3 px-3 max-w-[340px]">
                <p class="text-[12px] text-slate-600 truncate" :title="d.description || ''">
                  {{ d.description || '—' }}
                </p>
              </td>
              <td class="py-3 px-3 text-right tabular text-slate-600 whitespace-nowrap">{{ d.sortOrder }}</td>
              <td class="py-3 px-3 text-right tabular text-slate-600 whitespace-nowrap">
                <span>本体 {{ d.objectTypeCount }}</span>
                <span class="text-slate-300 mx-1">·</span>
                <span>沙盘 {{ d.simCount }}</span>
              </td>
              <td class="py-3 px-3 whitespace-nowrap">
                <span class="bz-tag" :class="d.status === 'ACTIVE' ? 'bz-tag-status-ok' : ''">
                  {{ d.status === 'ACTIVE' ? '启用' : '停用' }}
                </span>
              </td>
              <td class="py-3 px-4 text-right whitespace-nowrap">
                <div class="inline-flex items-center gap-1">
                  <button type="button" class="bz-btn-ghost h-7 px-2 text-[11.5px] text-blue-700 hover:bg-blue-50" @click="openEditDomain(d)">
                    编辑
                  </button>
                  <button
                    type="button"
                    class="bz-btn-ghost h-7 px-2 text-[11.5px]"
                    :class="d.status === 'ACTIVE' ? 'text-amber-700' : 'text-emerald-700'"
                    :disabled="d.domainCode === 'GENERAL'"
                    @click="toggleDomainStatus(d)"
                  >
                    {{ d.status === 'ACTIVE' ? '停用' : '启用' }}
                  </button>
                  <button
                    v-if="!d.isSystem"
                    type="button"
                    class="bz-btn-ghost h-7 px-2 text-[11.5px] text-rose-700"
                    @click="confirmDeleteDomain(d)"
                  >
                    删除
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- =================================================================
         MODAL 1: 新建 / 编辑用户（含树形部门选择 + 树形多选 ABAC 数据域）
         ================================================================= -->
    <div v-if="userModalOpen" class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4" @click.self="userModalOpen = false">
      <div class="w-full max-w-3xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex items-start justify-between border-b border-slate-200 pb-3 shrink-0">
          <div>
            <h3 class="text-[15px] font-semibold text-slate-900">
              {{ editingUser ? `编辑用户：${userForm.displayName}（@${userForm.username}）` : '新建员工账号' }}
            </h3>
            <p class="text-[11.5px] text-slate-500 mt-0.5">绑定所属组织部门、一个或多个角色，以及树形行级 ABAC 数据域范围</p>
          </div>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400" @click="userModalOpen = false">✕</button>
        </div>

        <div class="space-y-4 overflow-y-auto flex-1 pr-1 text-[12.5px]">
          <!-- Basic Profile -->
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1">
              <span class="font-medium text-slate-700">登录账号 (username) *</span>
              <input v-model="userForm.username" :disabled="editingUser" placeholder="例如：chen.dispatch" class="bz-input w-full h-9 px-3 font-mono" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">员工姓名 (displayName) *</span>
              <input v-model="userForm.displayName" placeholder="例如：陈调度" class="bz-input w-full h-9 px-3" />
            </label>
            <label v-if="!editingUser" class="space-y-1">
              <span class="font-medium text-slate-700">初始登录密码（留空默认 Baize@2026）</span>
              <input v-model="userForm.password" type="password" placeholder="至少 6 位，留空默认 Baize@2026" class="bz-input w-full h-9 px-3" />
            </label>
            <div class="space-y-1">
              <span class="block font-medium text-slate-700">所属部门 / 场站 *</span>
              <OrgTreeSelect
                v-model="userForm.deptCode"
                :tree="deptTree"
                :flat="deptFlat"
                placeholder="请选择所属组织部门"
                @change="onUserDeptChange"
              />
            </div>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">岗位称呼</span>
              <input v-model="userForm.jobTitle" placeholder="例如：城东场站值班调度员" class="bz-input w-full h-9 px-3" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">联系电话</span>
              <input v-model="userForm.phone" placeholder="选填" class="bz-input w-full h-9 px-3" />
            </label>
          </div>

          <!-- Role Assignment -->
          <div class="space-y-2 pt-1">
            <div class="flex items-center justify-between">
              <span class="font-semibold text-slate-800">分配角色（支持多角色兼岗，首个选中的为主角色）*</span>
              <span class="text-[11px] text-slate-400">已选 {{ userForm.roleCodes.length }} 个</span>
            </div>
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-2">
              <label
                v-for="r in roles.filter((x) => x.status === 'ACTIVE')"
                :key="r.roleCode"
                class="rounded-[10px] border p-2.5 flex items-start gap-2.5 cursor-pointer transition"
                :class="userForm.roleCodes.includes(r.roleCode) ? 'border-blue-300 bg-blue-50/50' : 'border-slate-200 hover:bg-slate-50'"
              >
                <input
                  type="checkbox"
                  class="mt-0.5 rounded border-slate-300 text-blue-700"
                  :checked="userForm.roleCodes.includes(r.roleCode)"
                  @change="toggleArrayItem(userForm.roleCodes, r.roleCode)"
                />
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-1.5 flex-wrap">
                    <span class="font-semibold text-slate-900">{{ r.roleName }}</span>
                    <span v-if="userForm.roleCodes[0] === r.roleCode" class="bz-tag bz-tag-accent text-[10px]">主角色</span>
                    <span v-if="r.sodReadonly" class="bz-tag bz-tag-status-danger text-[10px]">SoD</span>
                  </div>
                  <div class="text-[11px] text-slate-500 font-mono mt-0.5">{{ r.roleCode }} · {{ r.defaultRowScopeMode }}</div>
                </div>
              </label>
            </div>
          </div>

          <!-- ABAC Data Scope Interactive Checkbox Org Tree -->
          <div class="rounded-[10px] border border-slate-200 bg-[#F8FAFC] p-3.5 space-y-2.5">
            <div class="flex items-center justify-between flex-wrap gap-2">
              <div>
                <div class="font-semibold text-slate-800">行级 ABAC 数据域授权（允许访问的部门/场站 · 组织架构树）</div>
                <div class="text-[11px] text-slate-500">勾选某上级单位时，其下属场站与班组将自动显示「随上级覆盖」并生效</div>
              </div>
              <div class="flex items-center gap-2">
                <button
                  v-if="!userForm.allowedDepotIds.includes('ALL')"
                  type="button"
                  class="bz-btn-ghost h-6 px-2 text-[11px]"
                  @click="selectOnlyOwnDept"
                >
                  仅选本部门
                </button>
                <button
                  v-if="!userForm.allowedDepotIds.includes('ALL')"
                  type="button"
                  class="bz-btn-ghost h-6 px-2 text-[11px]"
                  @click="expandAllAbacTree"
                >
                  展开
                </button>
                <button
                  v-if="!userForm.allowedDepotIds.includes('ALL')"
                  type="button"
                  class="bz-btn-ghost h-6 px-2 text-[11px]"
                  @click="collapseAbacTree"
                >
                  折叠
                </button>
                <label class="inline-flex items-center gap-1.5 text-[12px] font-medium text-blue-700 cursor-pointer pl-1">
                  <input
                    type="checkbox"
                    :checked="userForm.allowedDepotIds.includes('ALL')"
                    @change="toggleAllDepots"
                  />
                  全集团全域 (ALL)
                </label>
              </div>
            </div>

            <div
              v-if="userForm.allowedDepotIds.includes('ALL')"
              class="rounded-lg bg-blue-50/70 border border-blue-200 px-3 py-2 text-[12px] text-blue-800 flex items-center justify-between"
            >
              <span>已开启 <strong>全集团全域 (ALL)</strong> 授权，允许访问组织架构树内全部现有及未来新增部门/场站数据。</span>
            </div>

            <div v-else class="space-y-2">
              <div class="rounded-[10px] bg-white border border-slate-200 p-2.5 max-h-56 overflow-y-auto space-y-1">
                <OrgTreeBranch
                  v-for="root in deptTree"
                  :key="root.deptCode"
                  :node="root"
                  mode="checkbox"
                  :expanded-codes="abacTreeExpanded"
                  :checked-codes="userForm.allowedDepotIds"
                  @toggle-expand="toggleExpandSet(abacTreeExpanded, $event)"
                  @toggle-check="toggleAbacDeptCheck"
                />
              </div>

              <!-- Selected Summary Chips -->
              <div class="flex flex-wrap items-center gap-1.5 pt-0.5 text-[11px]">
                <span class="text-slate-500">已勾选根节点：</span>
                <span v-if="userForm.allowedDepotIds.length === 0" class="text-amber-700">未选择（保存时默认归属本部门）</span>
                <span
                  v-for="code in userForm.allowedDepotIds"
                  :key="code"
                  class="bz-tag bz-tag-accent"
                >
                  {{ auth.deptLabelMap[code] || code }}
                  <button type="button" class="ml-0.5 hover:text-blue-950" @click="toggleAbacDeptCheck(code)">✕</button>
                </span>
              </div>
            </div>
          </div>

          <!-- Options -->
          <div class="flex flex-wrap items-center gap-5 pt-1 text-[12px]">
            <label class="inline-flex items-center gap-2 cursor-pointer text-slate-700">
              <input v-model="userForm.inheritRolePolicy" type="checkbox" />
              继承所绑角色的四维权限模板（推荐）
            </label>
            <label class="inline-flex items-center gap-2 cursor-pointer text-slate-700">
              <input v-model="userForm.isDemoPreset" type="checkbox" />
              加入顶部栏「演示模式快捷切换」清单
            </label>
          </div>
        </div>

        <div class="flex justify-end gap-2 pt-3 border-t border-slate-200 shrink-0">
          <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="userModalOpen = false">取消</button>
          <button type="button" class="bz-btn-primary h-8 px-4 text-[12px]" :disabled="saving" @click="submitUser">
            {{ saving ? '保存中...' : '保存用户' }}
          </button>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 2: 新建 / 编辑角色（可视化四维权限模板）
         ================================================================= -->
    <div v-if="roleModalOpen" class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4" @click.self="roleModalOpen = false">
      <div class="w-full max-w-4xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex items-start justify-between border-b border-slate-200 pb-3 shrink-0">
          <div>
            <h3 class="text-[15px] font-semibold text-slate-900">
              {{ editingRole ? `编辑角色权限模板：${roleForm.roleName}（${roleForm.roleCode}）` : '新建自定义角色' }}
            </h3>
            <p class="text-[11.5px] text-slate-500 mt-0.5">可视化配置该角色的菜单、数据源、行级模式、知识库 KB-ACL、Action 与 SoD 策略</p>
          </div>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400" @click="roleModalOpen = false">✕</button>
        </div>

        <div class="space-y-4 overflow-y-auto flex-1 pr-1 text-[12.5px]">
          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <label class="space-y-1">
              <span class="font-medium text-slate-700">角色编码 (roleCode) *</span>
              <input v-model="roleForm.roleCode" :disabled="editingRole" placeholder="例如：WATER_STATION_OP" class="bz-input w-full h-9 px-3 font-mono uppercase" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">角色名称 (roleName) *</span>
              <input v-model="roleForm.roleName" placeholder="例如：水务泵站运维员" class="bz-input w-full h-9 px-3" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">角色分类</span>
              <select v-model="roleForm.roleCategory" class="bz-input w-full h-9 px-2.5">
                <option value="FRONTLINE">一线执行岗位 (FRONTLINE)</option>
                <option value="SUPERVISOR">监管审计岗位 (SUPERVISOR)</option>
                <option value="ADMIN">系统管理岗位 (ADMIN)</option>
                <option value="CUSTOM">自定义业务角色 (CUSTOM)</option>
              </select>
            </label>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3 items-end">
            <label class="sm:col-span-2 space-y-1">
              <span class="font-medium text-slate-700">角色职责说明</span>
              <input v-model="roleForm.description" placeholder="一句话说明该角色的业务职责与权限边界" class="bz-input w-full h-9 px-3" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">默认行级范围模式</span>
              <select v-model="roleForm.defaultRowScopeMode" class="bz-input w-full h-9 px-2.5">
                <option v-for="m in catalog.rowScopeModes" :key="m.code" :value="m.code">{{ m.label }}</option>
              </select>
            </label>
          </div>

          <div class="flex flex-wrap items-center gap-5 rounded-lg bg-[#F8FAFC] border border-slate-200 px-3.5 py-2.5">
            <label class="inline-flex items-center gap-2 cursor-pointer text-slate-800 font-medium">
              <input v-model="roleForm.sodReadonly" type="checkbox" />
              启用职责分离（SoD 监管只读：禁止越级创建或修改一线业务工单）
            </label>
            <label class="inline-flex items-center gap-2 ml-auto text-[12px]">
              <span class="text-slate-600">状态：</span>
              <select v-model="roleForm.status" class="bz-input h-7 px-2 text-[12px]" :disabled="roleForm.roleCode === 'CONFIG_ADMIN'">
                <option value="ACTIVE">启用</option>
                <option value="DISABLED">停用</option>
              </select>
            </label>
          </div>

          <!-- 1. Menus -->
          <div class="space-y-1.5">
            <div class="font-semibold text-slate-800">可见功能菜单（allowedMenus）</div>
            <div class="grid grid-cols-2 sm:grid-cols-4 gap-2">
              <label
                v-for="m in catalog.menus"
                :key="m.code"
                class="rounded-lg border px-2.5 py-2 flex items-center gap-2 cursor-pointer"
                :class="roleForm.defaultMenus.includes(m.code) ? 'border-blue-300 bg-blue-50/50' : 'border-slate-200'"
              >
                <input
                  type="checkbox"
                  :checked="roleForm.defaultMenus.includes(m.code)"
                  @change="toggleArrayItem(roleForm.defaultMenus, m.code)"
                />
                <span class="text-[12px] font-medium text-slate-800 truncate">{{ m.label }}</span>
              </label>
            </div>
          </div>

          <!-- 2. Datasources & Knowledge Bases -->
          <div class="grid grid-cols-1 md:grid-cols-2 gap-3">
            <div class="rounded-[10px] border border-slate-200 p-3 space-y-2">
              <div class="font-semibold text-slate-800">① 允许访问的数据源</div>
              <div class="space-y-1.5 max-h-40 overflow-y-auto">
                <label v-for="ds in catalog.datasources" :key="ds.code" class="flex items-center gap-2 text-[12px] cursor-pointer">
                  <input
                    type="checkbox"
                    :checked="roleForm.defaultDatasources.includes(ds.code)"
                    @change="toggleAllAwareItem(roleForm.defaultDatasources, ds.code)"
                  />
                  <span class="font-medium text-slate-800">{{ ds.label }}</span>
                  <span class="ml-auto font-mono text-[10.5px] text-slate-400">{{ ds.code }}</span>
                </label>
              </div>
            </div>

            <div class="rounded-[10px] border border-slate-200 p-3 space-y-2">
              <div class="font-semibold text-slate-800">③ 业务分类知识库授权（KB-ACL）</div>
              <div class="space-y-1.5 max-h-40 overflow-y-auto">
                <label v-for="kb in catalog.knowledgeBases" :key="kb.code" class="flex items-center gap-2 text-[12px] cursor-pointer">
                  <input
                    type="checkbox"
                    :checked="roleForm.defaultKbIds.includes(kb.code)"
                    @change="toggleAllAwareItem(roleForm.defaultKbIds, kb.code)"
                  />
                  <span class="font-medium text-slate-800">{{ kb.label }}</span>
                  <span class="ml-auto font-mono text-[10.5px] text-slate-400">{{ kb.code }}</span>
                </label>
              </div>
            </div>
          </div>

          <!-- 3. Actions -->
          <div class="rounded-[10px] border border-slate-200 p-3 space-y-2">
            <div class="font-semibold text-slate-800">④ 受控写回 Action 权限清单</div>
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-1.5 max-h-44 overflow-y-auto">
              <label v-for="act in catalog.actions" :key="act.code" class="flex items-center gap-2 text-[12px] cursor-pointer px-2 py-1 rounded hover:bg-slate-50">
                <input
                  type="checkbox"
                  :checked="roleForm.defaultActions.includes(act.code)"
                  @change="toggleAllAwareItem(roleForm.defaultActions, act.code)"
                />
                <span class="font-medium text-slate-800 truncate">{{ act.label }}</span>
                <span class="ml-auto font-mono text-[10.5px] text-slate-400">{{ act.code }}</span>
              </label>
            </div>
          </div>
        </div>

        <div class="flex justify-end gap-2 pt-3 border-t border-slate-200 shrink-0">
          <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="roleModalOpen = false">取消</button>
          <button type="button" class="bz-btn-primary h-8 px-4 text-[12px]" :disabled="saving" @click="submitRole">
            {{ saving ? '保存中...' : '保存角色模板' }}
          </button>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 3: 新建 / 编辑部门（上级部门采用组织架构树下拉）
         ================================================================= -->
    <div v-if="deptModalOpen" class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4" @click.self="deptModalOpen = false">
      <div class="w-full max-w-lg glass-modal p-5 space-y-4 animate-in">
        <div class="flex items-start justify-between border-b border-slate-200 pb-3">
          <div>
            <h3 class="text-[15px] font-semibold text-slate-900">
              {{ editingDept ? `编辑部门：${deptForm.deptName}` : '新建部门 / 场站节点' }}
            </h3>
            <p class="text-[11.5px] text-slate-500 mt-0.5">部门编码将直接作为行级 ABAC 数据域编码（depot_id）参与权限校验</p>
          </div>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400" @click="deptModalOpen = false">✕</button>
        </div>

        <div class="space-y-3 text-[12.5px]">
          <div class="space-y-1">
            <span class="block font-medium text-slate-700">上级组织部门</span>
            <OrgTreeSelect
              v-model="deptForm.parentCode"
              :tree="deptTree"
              :flat="deptFlat"
              :allow-empty="true"
              empty-label="（无上级 · 作为顶级集团根节点）"
              :disabled-code="editingDept ? deptForm.deptCode : ''"
            />
          </div>
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1">
              <span class="font-medium text-slate-700">部门编码 (deptCode) *</span>
              <input v-model="deptForm.deptCode" :disabled="editingDept" placeholder="例如：DEPOT_SOUTH" class="bz-input w-full h-9 px-3 font-mono uppercase" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">部门名称 (deptName) *</span>
              <input v-model="deptForm.deptName" placeholder="例如：公交城南场站" class="bz-input w-full h-9 px-3" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">节点层级类型</span>
              <select v-model="deptForm.deptType" class="bz-input w-full h-9 px-2.5">
                <option value="GROUP">集团总部 (GROUP)</option>
                <option value="COMPANY">二级单位/职能部 (COMPANY)</option>
                <option value="DEPOT">场站/中心/部门 (DEPOT)</option>
                <option value="TEAM">班组/运维队 (TEAM)</option>
              </select>
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">负责人</span>
              <input v-model="deptForm.leaderName" placeholder="选填" class="bz-input w-full h-9 px-3" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">排序号</span>
              <input v-model.number="deptForm.sortOrder" type="number" class="bz-input w-full h-9 px-3" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">状态</span>
              <select v-model="deptForm.status" class="bz-input w-full h-9 px-2.5">
                <option value="ACTIVE">启用</option>
                <option value="DISABLED">停用</option>
              </select>
            </label>
          </div>
          <label class="block space-y-1">
            <span class="font-medium text-slate-700">部门描述</span>
            <input v-model="deptForm.description" placeholder="选填：职责范围或管辖片区" class="bz-input w-full h-9 px-3" />
          </label>
        </div>

        <div class="flex justify-end gap-2 pt-3 border-t border-slate-200">
          <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="deptModalOpen = false">取消</button>
          <button type="button" class="bz-btn-primary h-8 px-4 text-[12px]" :disabled="saving" @click="submitDept">
            {{ saving ? '保存中...' : '保存部门' }}
          </button>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 4: 实时有效四维权限快照
         ================================================================= -->
    <div v-if="snapshotModalOpen && permSnapshot" class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4" @click.self="snapshotModalOpen = false">
      <div class="w-full max-w-2xl glass-modal p-5 space-y-3.5 max-h-[88vh] flex flex-col animate-in">
        <div class="flex items-start justify-between border-b border-slate-200 pb-3 shrink-0">
          <div>
            <h3 class="text-[15px] font-semibold text-slate-900">
              {{ permSnapshot.displayName }}（@{{ permSnapshot.username }}）· 实时有效四维权限快照
            </h3>
            <p class="text-[11.5px] text-slate-500 mt-0.5">
              {{ permSnapshot.groupName }} / {{ permSnapshot.companyName }} / {{ permSnapshot.depotName }}
            </p>
          </div>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400" @click="snapshotModalOpen = false">✕</button>
        </div>

        <div class="space-y-3 overflow-y-auto flex-1 pr-0.5 text-[12px]">
          <div class="bz-card p-3 space-y-1.5">
            <div class="font-semibold text-slate-800">绑定角色与菜单</div>
            <div class="flex flex-wrap gap-1.5">
              <span v-for="r in (permSnapshot.roleNames || [])" :key="r" class="bz-tag bz-tag-accent">{{ r }}</span>
              <span v-if="permSnapshot.sodReadonly" class="bz-tag bz-tag-status-danger">SoD 监管只读生效中</span>
            </div>
            <div class="flex flex-wrap gap-1.5 pt-1">
              <span v-for="m in permSnapshot.allowedMenus" :key="m" class="bz-tag font-mono">{{ m }}</span>
            </div>
          </div>

          <div class="bz-card p-3 space-y-1.5">
            <div class="font-semibold text-slate-800">② ABAC 生效部门/场站域（含子树自动展开 · 模式：{{ permSnapshot.rowScopeMode }}）</div>
            <div class="flex flex-wrap gap-1.5">
              <span v-for="d in permSnapshot.allowedDepotIds" :key="d" class="bz-tag font-mono">
                {{ auth.deptLabelMap[d] ? `${auth.deptLabelMap[d]} (${d})` : d }}
              </span>
            </div>
          </div>

          <div class="bz-card p-3 space-y-1.5">
            <div class="font-semibold text-slate-800">① 数据源与 ③ 知识库 KB-ACL</div>
            <div class="flex flex-wrap gap-1.5">
              <span v-for="ds in permSnapshot.allowedDatasources" :key="ds" class="bz-tag font-mono">{{ ds }}</span>
            </div>
            <div class="flex flex-wrap gap-1.5 pt-1">
              <span v-for="kb in permSnapshot.allowedKbIds" :key="kb" class="bz-tag font-mono">{{ kb }}</span>
            </div>
          </div>

          <div class="bz-card p-3 space-y-1.5">
            <div class="font-semibold text-slate-800">④ 授权写回 Action</div>
            <div class="flex flex-wrap gap-1.5">
              <span v-for="a in permSnapshot.allowedActions" :key="a" class="bz-tag font-mono">{{ a }}</span>
            </div>
          </div>
        </div>

        <div class="flex justify-end pt-2 border-t border-slate-200 shrink-0">
          <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="snapshotModalOpen = false">关闭</button>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 5: 管理员重置密码
         ================================================================= -->
    <div v-if="resetPwdModalOpen && resetPwdTarget" class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4" @click.self="resetPwdModalOpen = false">
      <div class="w-full max-w-md glass-modal p-5 space-y-4 animate-in">
        <div class="flex items-start justify-between border-b border-slate-200 pb-3">
          <div>
            <h3 class="text-[15px] font-semibold text-slate-900">重置员工登录密码</h3>
            <p class="text-[11.5px] text-slate-500 mt-0.5">
              目标账号：{{ resetPwdTarget.displayName }}（@{{ resetPwdTarget.username }}），同时将自动解除登录锁定
            </p>
          </div>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400" @click="resetPwdModalOpen = false">✕</button>
        </div>
        <label class="block space-y-1 text-[12.5px]">
          <span class="font-medium text-slate-700">新密码（至少 6 位）</span>
          <input v-model="resetPwdValue" type="text" class="bz-input w-full h-9 px-3 font-mono" />
        </label>
        <div class="flex justify-end gap-2 pt-2 border-t border-slate-200">
          <button type="button" class="bz-btn-secondary h-8 px-3.5 text-[12px]" @click="resetPwdModalOpen = false">取消</button>
          <button type="button" class="bz-btn-primary h-8 px-4 text-[12px]" :disabled="saving" @click="submitResetPwd">
            确认重置
          </button>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 6: 新建 / 编辑行业域
         ================================================================= -->
    <div v-if="domainModalOpen" class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4" @click.self="domainModalOpen = false">
      <div class="w-full max-w-lg glass-modal p-5 space-y-4 animate-in">
        <div class="flex items-center justify-between border-b border-slate-200 pb-3">
          <h3 class="text-[15px] font-semibold text-slate-900">
            {{ editingDomain ? `编辑行业域：${domainForm.domainName}` : '新建行业域' }}
          </h3>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400" @click="domainModalOpen = false">✕</button>
        </div>

        <div class="space-y-3 text-[12.5px]">
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1">
              <span class="font-medium text-slate-700">行业域编码 (domainCode) *</span>
              <input
                v-model="domainForm.domainCode"
                :disabled="editingDomain"
                placeholder="例如：ENERGY / PORT"
                class="bz-input w-full h-9 px-3 font-mono uppercase"
              />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">行业域名称 (domainName) *</span>
              <input
                v-model="domainForm.domainName"
                placeholder="例如：新能源充电站"
                class="bz-input w-full h-9 px-3"
              />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">排序号</span>
              <input v-model.number="domainForm.sortOrder" type="number" class="bz-input w-full h-9 px-3 tabular" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">状态</span>
              <select v-model="domainForm.status" class="bz-input w-full h-9 px-2.5" :disabled="domainForm.domainCode === 'GENERAL'">
                <option value="ACTIVE">启用</option>
                <option value="DISABLED">停用</option>
              </select>
            </label>
          </div>
          <label class="block space-y-1">
            <span class="font-medium text-slate-700">业务说明</span>
            <textarea
              v-model="domainForm.description"
              rows="2"
              placeholder="简述该行业域覆盖的业务板块与资产场景"
              class="bz-input w-full px-3 py-2 resize-none"
            ></textarea>
          </label>
        </div>

        <div class="flex justify-end gap-2 pt-3 border-t border-slate-200">
          <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="domainModalOpen = false">取消</button>
          <button type="button" class="bz-btn-primary h-8 px-4 text-[12px]" :disabled="saving" @click="submitDomain">
            {{ saving ? '保存中...' : '保存行业域' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import ModelSettings from '@/components/ModelSettings.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import http, { type ApiResponse, extractErrorMessage } from '@/api/http'
import { useAuthStore, type UserContext } from '@/stores/auth'
import OrgTreeBranch, { type OrgDeptNode } from '@/components/OrgTreeBranch.vue'
import OrgChartNode from '@/components/OrgChartNode.vue'
import OrgTreeSelect from '@/components/OrgTreeSelect.vue'

interface RoleItem {
  id: number
  roleCode: string
  roleName: string
  roleCategory: string
  description: string
  isSystem: boolean
  status: string
  defaultMenus: string[]
  defaultDatasources: string[]
  defaultRowScopeMode: string
  defaultKbIds: string[]
  defaultActions: string[]
  sodReadonly: boolean
  userCount: number
}

interface UserItem {
  id: number
  userCode: string
  username: string
  displayName: string
  roleCode: string
  roleName: string
  roleCodes: string[]
  roleNames: string[]
  groupName: string
  companyName: string
  deptCode: string
  depotId: string
  depotName: string
  jobTitle: string
  phone: string
  email: string
  avatarBadge: string
  status: string
  locked: boolean
  isDemoPreset: boolean
  inheritRolePolicy: boolean
  allowedDepotIds: string[]
  tempGrants: Array<Record<string, unknown>>
}

interface CatalogItem {
  code: string
  label: string
  description: string
}

interface IndustryDomainItem {
  id: number
  domainCode: string
  domainName: string
  description: string
  sortOrder: number
  isSystem: boolean
  status: string
  objectTypeCount: number
  simCount: number
}

const auth = useAuthStore()

type Tab = 'users'|'roles'|'departments'|'domains'|'models'
const activeTab=ref<Tab>('users')
const modelSettings=ref<InstanceType<typeof ModelSettings>>()
function switchTab(tab:Tab){
  if(tab!==activeTab.value && (!modelSettings.value||modelSettings.value.canLeave()))activeTab.value=tab
}
const loading = ref(false)
const saving = ref(false)

const users = ref<UserItem[]>([])
const totalUsersCount = ref(0)
const roles = ref<RoleItem[]>([])
const deptFlat = ref<OrgDeptNode[]>([])
const deptTree = ref<OrgDeptNode[]>([])
const domains = ref<IndustryDomainItem[]>([])
const domainKeyword = ref('')
const domainStatusFilter = ref<'ALL' | 'ACTIVE' | 'DISABLED'>('ALL')

// Tree Expand States (independent per tree for crisp UX)
const userTreeExpanded = ref<Set<string>>(new Set())
const deptTreeExpanded = ref<Set<string>>(new Set())
const abacTreeExpanded = ref<Set<string>>(new Set())

const userTreeKeyword = ref('')
const deptKeyword = ref('')
const deptViewMode = ref<'tree' | 'chart'>('tree')
const selectedManageDeptCode = ref('')

const catalog = reactive({
  menus: [] as CatalogItem[],
  datasources: [] as CatalogItem[],
  knowledgeBases: [] as CatalogItem[],
  actions: [] as CatalogItem[],
  rowScopeModes: [] as CatalogItem[]
})

const userFilter = reactive({
  keyword: '',
  deptCode: '',
  roleCode: '',
  status: 'ALL'
})
const roleKeyword = ref('')

// Modals
const userModalOpen = ref(false)
const editingUser = ref(false)
const userForm = reactive({
  userCode: '',
  username: '',
  displayName: '',
  password: '',
  deptCode: 'DEPOT_WEST',
  jobTitle: '',
  phone: '',
  email: '',
  roleCodes: ['DEPOT_DISPATCHER'] as string[],
  allowedDepotIds: ['DEPOT_WEST'] as string[],
  inheritRolePolicy: true,
  isDemoPreset: false
})

const roleModalOpen = ref(false)
const editingRole = ref(false)
const roleForm = reactive({
  roleCode: '',
  roleName: '',
  roleCategory: 'CUSTOM',
  description: '',
  status: 'ACTIVE',
  defaultMenus: ['workspace', 'events', 'knowledge'] as string[],
  defaultDatasources: ['DS_HOSTED_BUS'] as string[],
  defaultRowScopeMode: 'DEPOT',
  defaultKbIds: ['KB_BUS_SAFE'] as string[],
  defaultActions: [] as string[],
  sodReadonly: false
})

const deptModalOpen = ref(false)
const editingDept = ref(false)
const deptForm = reactive({
  deptCode: '',
  deptName: '',
  parentCode: 'COMP_BUS_1',
  deptType: 'DEPOT',
  leaderName: '',
  sortOrder: 50,
  status: 'ACTIVE',
  description: ''
})

const snapshotModalOpen = ref(false)
const permSnapshot = ref<UserContext | null>(null)

const resetPwdModalOpen = ref(false)
const resetPwdTarget = ref<UserItem | null>(null)
const resetPwdValue = ref('Baize@2026')

const domainModalOpen = ref(false)
const editingDomain = ref(false)
const domainForm = reactive({
  domainCode: '',
  domainName: '',
  description: '',
  sortOrder: 50,
  status: 'ACTIVE'
})

// --- Recursive Tree Filter Helper ---
function filterOrgTree(nodes: OrgDeptNode[], keyword: string): OrgDeptNode[] {
  const kw = keyword.trim().toLowerCase()
  if (!kw) return nodes
  const out: OrgDeptNode[] = []
  for (const n of nodes) {
    const matchedSelf =
      n.deptName.toLowerCase().includes(kw) ||
      n.deptCode.toLowerCase().includes(kw) ||
      (n.leaderName || '').toLowerCase().includes(kw)
    const matchedChildren = n.children ? filterOrgTree(n.children, kw) : []
    if (matchedSelf || matchedChildren.length > 0) {
      out.push({
        ...n,
        children: matchedSelf ? n.children : matchedChildren
      })
    }
  }
  return out
}

function collectAllCodes(nodes: OrgDeptNode[]): Set<string> {
  const set = new Set<string>()
  const walk = (list: OrgDeptNode[]) => {
    for (const n of list) {
      set.add(n.deptCode)
      if (n.children) walk(n.children)
    }
  }
  walk(nodes)
  return set
}

function collectDescendantCodes(targetCode: string): Set<string> {
  const result = new Set<string>()
  for (const d of deptFlat.value) {
    const ancs = (d.ancestors || '').split(',').map((s) => s.trim())
    if (ancs.includes(targetCode)) {
      result.add(d.deptCode)
    }
  }
  return result
}

const filteredUserDeptTree = computed(() => filterOrgTree(deptTree.value, userTreeKeyword.value))
const filteredManageDeptTree = computed(() => filterOrgTree(deptTree.value, deptKeyword.value))

const effectiveUserTreeExpanded = computed(() =>
  userTreeKeyword.value.trim() ? collectAllCodes(filteredUserDeptTree.value) : userTreeExpanded.value
)
const effectiveDeptTreeExpanded = computed(() =>
  deptKeyword.value.trim() ? collectAllCodes(filteredManageDeptTree.value) : deptTreeExpanded.value
)

const filteredRoles = computed(() => {
  const kw = roleKeyword.value.trim().toLowerCase()
  if (!kw) return roles.value
  return roles.value.filter(
    (r) =>
      r.roleName.toLowerCase().includes(kw) ||
      r.roleCode.toLowerCase().includes(kw) ||
      r.description.toLowerCase().includes(kw)
  )
})

const filteredDomains = computed(() => {
  const kw = domainKeyword.value.trim().toLowerCase()
  return domains.value.filter((d) => {
    if (domainStatusFilter.value !== 'ALL' && d.status !== domainStatusFilter.value) return false
    if (!kw) return true
    return (
      d.domainName.toLowerCase().includes(kw) ||
      d.domainCode.toLowerCase().includes(kw) ||
      (d.description || '').toLowerCase().includes(kw)
    )
  })
})

function toggleExpandSet(target: Set<string>, code: string) {
  if (target.has(code)) {
    target.delete(code)
  } else {
    target.add(code)
  }
  // 触发响应式 Set 更新
  if (target === userTreeExpanded.value) userTreeExpanded.value = new Set(target)
  else if (target === deptTreeExpanded.value) deptTreeExpanded.value = new Set(target)
  else if (target === abacTreeExpanded.value) abacTreeExpanded.value = new Set(target)
}

function expandAllUserTree() {
  userTreeExpanded.value = collectAllCodes(deptTree.value)
}
function collapseUserTree() {
  userTreeExpanded.value = new Set(deptTree.value.map((r) => r.deptCode))
}

function expandAllDeptTree() {
  deptTreeExpanded.value = collectAllCodes(deptTree.value)
}
function collapseDeptTree() {
  deptTreeExpanded.value = new Set(deptTree.value.map((r) => r.deptCode))
}

function expandAllAbacTree() {
  abacTreeExpanded.value = collectAllCodes(deptTree.value)
}
function collapseAbacTree() {
  abacTreeExpanded.value = new Set(deptTree.value.map((r) => r.deptCode))
}

function formatDepotScope(depots: string[]): string {
  if (!depots || depots.length === 0) return '本部门'
  if (depots.includes('ALL')) return '全集团全域 (ALL)'
  const labels = depots.map((c) => auth.deptLabelMap[c] || c)
  return labels.length > 2 ? `${labels.slice(0, 2).join('、')} 等 ${labels.length} 项` : labels.join('、')
}

function toggleArrayItem(arr: string[], val: string) {
  const idx = arr.indexOf(val)
  if (idx >= 0) {
    arr.splice(idx, 1)
  } else {
    arr.push(val)
  }
}

function toggleAllAwareItem(arr: string[], val: string) {
  if (val === 'ALL') {
    if (arr.includes('ALL')) {
      arr.splice(0, arr.length)
    } else {
      arr.splice(0, arr.length, 'ALL')
    }
    return
  }
  const allIdx = arr.indexOf('ALL')
  if (allIdx >= 0) {
    arr.splice(allIdx, 1)
  }
  toggleArrayItem(arr, val)
}

/**
 * ABAC 树形勾选：
 * 勾选上级节点时，自动清理其已被涵盖的冗余子孙节点编码，保持授权集合干净无冗余。
 */
function toggleAbacDeptCheck(deptCode: string) {
  const allIdx = userForm.allowedDepotIds.indexOf('ALL')
  if (allIdx >= 0) {
    userForm.allowedDepotIds.splice(allIdx, 1)
  }
  const idx = userForm.allowedDepotIds.indexOf(deptCode)
  if (idx >= 0) {
    userForm.allowedDepotIds.splice(idx, 1)
  } else {
    const descendants = collectDescendantCodes(deptCode)
    const cleaned = userForm.allowedDepotIds.filter((c) => !descendants.has(c))
    cleaned.push(deptCode)
    userForm.allowedDepotIds.splice(0, userForm.allowedDepotIds.length, ...cleaned)
  }
}

function toggleAllDepots() {
  if (userForm.allowedDepotIds.includes('ALL')) {
    userForm.allowedDepotIds.splice(0, userForm.allowedDepotIds.length, userForm.deptCode)
  } else {
    userForm.allowedDepotIds.splice(0, userForm.allowedDepotIds.length, 'ALL')
  }
}

function selectOnlyOwnDept() {
  if (userForm.deptCode) {
    userForm.allowedDepotIds.splice(0, userForm.allowedDepotIds.length, userForm.deptCode)
  }
}

function onUserDeptChange() {
  if (!editingUser.value && !userForm.allowedDepotIds.includes('ALL')) {
    userForm.allowedDepotIds.splice(0, userForm.allowedDepotIds.length, userForm.deptCode)
  }
}

async function loadCatalog() {
  const res = await http.get<
    ApiResponse<{
      menus: CatalogItem[]
      datasources: CatalogItem[]
      knowledgeBases: CatalogItem[]
      actions: CatalogItem[]
      rowScopeModes: CatalogItem[]
    }>
  >('/iam/permission-catalog')
  const d = res.data.data
  catalog.menus = d.menus || []
  catalog.datasources = d.datasources || []
  catalog.knowledgeBases = d.knowledgeBases || []
  catalog.actions = d.actions || []
  catalog.rowScopeModes = d.rowScopeModes || []
}

async function loadDepartments() {
  const res = await http.get<ApiResponse<{ flat: OrgDeptNode[]; tree: OrgDeptNode[]; labelMap: Record<string, string> }>>(
    '/iam/departments'
  )
  deptFlat.value = res.data.data.flat || []
  deptTree.value = res.data.data.tree || []
  if (res.data.data.labelMap) {
    auth.deptLabelMap = { ...auth.deptLabelMap, ...res.data.data.labelMap }
  }
  const allCodes = collectAllCodes(deptTree.value)
  if (userTreeExpanded.value.size === 0) userTreeExpanded.value = new Set(allCodes)
  if (deptTreeExpanded.value.size === 0) deptTreeExpanded.value = new Set(allCodes)
  if (abacTreeExpanded.value.size === 0) abacTreeExpanded.value = new Set(allCodes)
}

async function loadRoles() {
  const res = await http.get<ApiResponse<RoleItem[]>>('/iam/roles')
  roles.value = res.data.data || []
}

async function loadDomains() {
  const res = await http.get<ApiResponse<IndustryDomainItem[]>>('/iam/domains')
  domains.value = res.data.data || []
}

async function loadUsers() {
  const params: Record<string, string> = {}
  if (userFilter.keyword.trim()) params.keyword = userFilter.keyword.trim()
  if (userFilter.deptCode) params.deptCode = userFilter.deptCode
  if (userFilter.roleCode) params.roleCode = userFilter.roleCode
  if (userFilter.status && userFilter.status !== 'ALL') params.status = userFilter.status
  const res = await http.get<ApiResponse<UserItem[]>>('/iam/users', { params })
  users.value = res.data.data || []
  if (!userFilter.keyword && !userFilter.deptCode && !userFilter.roleCode && userFilter.status === 'ALL') {
    totalUsersCount.value = users.value.length
  }
}

async function reloadAll() {
  loading.value = true
  try {
    await Promise.all([loadCatalog(), loadDepartments(), loadRoles(), loadUsers(), loadDomains()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '加载系统管理数据失败'), 'danger')
  } finally {
    loading.value = false
  }
}

function selectFilterDept(code: string) {
  userFilter.deptCode = code
  loadUsers()
}

// --- User CRUD ---
function openCreateUser() {
  editingUser.value = false
  const defaultDept = userFilter.deptCode || deptFlat.value.find((d) => d.deptType === 'DEPOT')?.deptCode || 'DEPOT_WEST'
  userForm.userCode = ''
  userForm.username = ''
  userForm.displayName = ''
  userForm.password = ''
  userForm.deptCode = defaultDept
  userForm.jobTitle = ''
  userForm.phone = ''
  userForm.email = ''
  userForm.roleCodes = ['DEPOT_DISPATCHER']
  userForm.allowedDepotIds = [defaultDept]
  userForm.inheritRolePolicy = true
  userForm.isDemoPreset = false
  abacTreeExpanded.value = collectAllCodes(deptTree.value)
  userModalOpen.value = true
}

function openEditUser(u: UserItem) {
  editingUser.value = true
  userForm.userCode = u.userCode
  userForm.username = u.username
  userForm.displayName = u.displayName
  userForm.password = ''
  userForm.deptCode = u.deptCode || u.depotId
  userForm.jobTitle = u.jobTitle
  userForm.phone = u.phone || ''
  userForm.email = u.email || ''
  userForm.roleCodes = [...(u.roleCodes || [u.roleCode])]
  userForm.allowedDepotIds = [...(u.allowedDepotIds || [u.depotId])]
  userForm.inheritRolePolicy = u.inheritRolePolicy
  userForm.isDemoPreset = u.isDemoPreset
  abacTreeExpanded.value = collectAllCodes(deptTree.value)
  userModalOpen.value = true
}

async function submitUser() {
  if (!userForm.username.trim() || !userForm.displayName.trim()) {
    auth.showToast('请填写登录账号与员工姓名', 'amber')
    return
  }
  if (userForm.roleCodes.length === 0) {
    auth.showToast('请至少选择一个角色', 'amber')
    return
  }
  saving.value = true
  try {
    const payload = {
      username: userForm.username.trim(),
      displayName: userForm.displayName.trim(),
      password: userForm.password || undefined,
      deptCode: userForm.deptCode,
      jobTitle: userForm.jobTitle.trim(),
      phone: userForm.phone.trim(),
      email: userForm.email.trim(),
      roleCodes: userForm.roleCodes,
      allowedDepotIds: userForm.allowedDepotIds,
      inheritRolePolicy: userForm.inheritRolePolicy,
      isDemoPreset: userForm.isDemoPreset
    }
    if (editingUser.value) {
      await http.put(`/iam/users/${userForm.userCode}`, payload)
      auth.showToast(`已更新用户 [${userForm.displayName}]`, 'success')
    } else {
      await http.post('/iam/users', payload)
      auth.showToast(`已新建用户 [${userForm.displayName}]（账号：${userForm.username}）`, 'success')
    }
    userModalOpen.value = false
    await Promise.all([loadUsers(), loadRoles(), loadDepartments(), auth.refreshCurrentUser()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '保存用户失败'), 'danger')
  } finally {
    saving.value = false
  }
}

async function toggleUserStatus(u: UserItem) {
  const nextStatus = u.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await http.put(`/iam/users/${u.userCode}/status`, { status: nextStatus })
    auth.showToast(`账号 [${u.displayName}] 已${nextStatus === 'ACTIVE' ? '启用' : '禁用'}`, 'success')
    await Promise.all([loadUsers(), auth.loadPresetRoles()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '状态更新失败'), 'danger')
  }
}

function openResetPwd(u: UserItem) {
  resetPwdTarget.value = u
  resetPwdValue.value = 'Baize@2026'
  resetPwdModalOpen.value = true
}

async function submitResetPwd() {
  if (!resetPwdTarget.value) return
  saving.value = true
  try {
    await http.post(`/iam/users/${resetPwdTarget.value.userCode}/reset-password`, {
      newPassword: resetPwdValue.value
    })
    auth.showToast(`已重置 [${resetPwdTarget.value.displayName}] 密码并解除锁定`, 'success')
    resetPwdModalOpen.value = false
    await loadUsers()
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '重置密码失败'), 'danger')
  } finally {
    saving.value = false
  }
}

async function confirmDeleteUser(u: UserItem) {
  if (!window.confirm(`确认删除员工账号「${u.displayName}（@${u.username}）」？该操作不可撤销。`)) return
  try {
    await http.delete(`/iam/users/${u.userCode}`)
    auth.showToast(`已删除账号 [${u.displayName}]`, 'success')
    await Promise.all([loadUsers(), loadRoles(), loadDepartments()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '删除用户失败'), 'danger')
  }
}

async function openPermSnapshot(u: UserItem) {
  try {
    const res = await http.get<ApiResponse<UserContext>>(`/iam/users/${u.userCode}/effective-permissions`)
    permSnapshot.value = res.data.data
    snapshotModalOpen.value = true
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '获取实时权限快照失败'), 'danger')
  }
}

// --- Role CRUD ---
function openCreateRole() {
  editingRole.value = false
  roleForm.roleCode = ''
  roleForm.roleName = ''
  roleForm.roleCategory = 'CUSTOM'
  roleForm.description = ''
  roleForm.status = 'ACTIVE'
  roleForm.defaultMenus = ['workspace', 'events', 'knowledge']
  roleForm.defaultDatasources = ['DS_HOSTED_BUS']
  roleForm.defaultRowScopeMode = 'DEPOT'
  roleForm.defaultKbIds = ['KB_BUS_SAFE']
  roleForm.defaultActions = []
  roleForm.sodReadonly = false
  roleModalOpen.value = true
}

function openEditRole(r: RoleItem) {
  editingRole.value = true
  roleForm.roleCode = r.roleCode
  roleForm.roleName = r.roleName
  roleForm.roleCategory = r.roleCategory
  roleForm.description = r.description || ''
  roleForm.status = r.status
  roleForm.defaultMenus = [...(r.defaultMenus || [])]
  roleForm.defaultDatasources = [...(r.defaultDatasources || [])]
  roleForm.defaultRowScopeMode = r.defaultRowScopeMode
  roleForm.defaultKbIds = [...(r.defaultKbIds || [])]
  roleForm.defaultActions = [...(r.defaultActions || [])]
  roleForm.sodReadonly = r.sodReadonly
  roleModalOpen.value = true
}

async function submitRole() {
  if (!roleForm.roleCode.trim() || !roleForm.roleName.trim()) {
    auth.showToast('请填写角色编码与角色名称', 'amber')
    return
  }
  saving.value = true
  try {
    const payload = {
      roleCode: roleForm.roleCode.trim().toUpperCase(),
      roleName: roleForm.roleName.trim(),
      roleCategory: roleForm.roleCategory,
      description: roleForm.description.trim(),
      status: roleForm.status,
      defaultMenus: roleForm.defaultMenus,
      defaultDatasources: roleForm.defaultDatasources,
      defaultRowScopeMode: roleForm.defaultRowScopeMode,
      defaultKbIds: roleForm.defaultKbIds,
      defaultActions: roleForm.defaultActions,
      sodReadonly: roleForm.sodReadonly
    }
    if (editingRole.value) {
      await http.put(`/iam/roles/${roleForm.roleCode}`, payload)
      auth.showToast(`已更新角色 [${roleForm.roleName}] 权限模板`, 'success')
    } else {
      await http.post('/iam/roles', payload)
      auth.showToast(`已创建自定义角色 [${roleForm.roleName}]`, 'success')
    }
    roleModalOpen.value = false
    await Promise.all([loadRoles(), loadUsers(), auth.refreshCurrentUser(), auth.loadRoleOptions()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '保存角色失败'), 'danger')
  } finally {
    saving.value = false
  }
}

async function confirmDeleteRole(r: RoleItem) {
  if (!window.confirm(`确认删除自定义角色「${r.roleName}（${r.roleCode}）」？`)) return
  try {
    await http.delete(`/iam/roles/${r.roleCode}`)
    auth.showToast(`已删除角色 [${r.roleName}]`, 'success')
    await Promise.all([loadRoles(), auth.loadRoleOptions()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '删除角色失败'), 'danger')
  }
}

// --- Department CRUD ---
function openCreateDept(parentCode: string | null) {
  editingDept.value = false
  deptForm.deptCode = ''
  deptForm.deptName = ''
  deptForm.parentCode = parentCode || deptFlat.value[0]?.deptCode || ''
  deptForm.deptType = parentCode === 'GRP_ROOT' ? 'COMPANY' : 'DEPOT'
  deptForm.leaderName = ''
  deptForm.sortOrder = 50
  deptForm.status = 'ACTIVE'
  deptForm.description = ''
  deptModalOpen.value = true
}

function openEditDept(d: OrgDeptNode) {
  editingDept.value = true
  deptForm.deptCode = d.deptCode
  deptForm.deptName = d.deptName
  deptForm.parentCode = d.parentCode || ''
  deptForm.deptType = d.deptType
  deptForm.leaderName = d.leaderName || ''
  deptForm.sortOrder = d.sortOrder
  deptForm.status = d.status
  deptForm.description = d.description || ''
  deptModalOpen.value = true
}

async function submitDept() {
  if (!deptForm.deptCode.trim() || !deptForm.deptName.trim()) {
    auth.showToast('请填写部门编码与名称', 'amber')
    return
  }
  saving.value = true
  try {
    const payload = {
      deptCode: deptForm.deptCode.trim().toUpperCase(),
      deptName: deptForm.deptName.trim(),
      parentCode: deptForm.parentCode || null,
      deptType: deptForm.deptType,
      leaderName: deptForm.leaderName.trim(),
      sortOrder: deptForm.sortOrder,
      status: deptForm.status,
      description: deptForm.description.trim()
    }
    if (editingDept.value) {
      await http.put(`/iam/departments/${deptForm.deptCode}`, payload)
      auth.showToast(`已更新部门 [${deptForm.deptName}]`, 'success')
    } else {
      await http.post('/iam/departments', payload)
      auth.showToast(`已新建部门 [${deptForm.deptName}]`, 'success')
      // 自动展开父节点以便立即看到新下级
      if (deptForm.parentCode) {
        deptTreeExpanded.value = new Set([...deptTreeExpanded.value, deptForm.parentCode])
        userTreeExpanded.value = new Set([...userTreeExpanded.value, deptForm.parentCode])
      }
    }
    deptModalOpen.value = false
    await Promise.all([loadDepartments(), loadUsers(), auth.loadDeptOptions()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '保存部门失败'), 'danger')
  } finally {
    saving.value = false
  }
}

async function confirmDeleteDept(d: OrgDeptNode) {
  if (!window.confirm(`确认删除部门「${d.deptName}（${d.deptCode}）」？`)) return
  try {
    await http.delete(`/iam/departments/${d.deptCode}`)
    auth.showToast(`已删除部门 [${d.deptName}]`, 'success')
    await Promise.all([loadDepartments(), auth.loadDeptOptions()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '删除部门失败'), 'danger')
  }
}

// --- Industry Domain CRUD ---
function openCreateDomain() {
  editingDomain.value = false
  domainForm.domainCode = ''
  domainForm.domainName = ''
  domainForm.description = ''
  domainForm.sortOrder = (domains.value.length + 1) * 10
  domainForm.status = 'ACTIVE'
  domainModalOpen.value = true
}

function openEditDomain(d: IndustryDomainItem) {
  editingDomain.value = true
  domainForm.domainCode = d.domainCode
  domainForm.domainName = d.domainName
  domainForm.description = d.description || ''
  domainForm.sortOrder = d.sortOrder
  domainForm.status = d.status
  domainModalOpen.value = true
}

async function submitDomain() {
  if (!domainForm.domainCode.trim() || !domainForm.domainName.trim()) {
    auth.showToast('请填写行业域编码与名称', 'amber')
    return
  }
  saving.value = true
  try {
    const payload = {
      domainCode: domainForm.domainCode.trim().toUpperCase(),
      domainName: domainForm.domainName.trim(),
      description: domainForm.description.trim(),
      sortOrder: Number(domainForm.sortOrder) || 50,
      status: domainForm.status
    }
    if (editingDomain.value) {
      await http.put(`/iam/domains/${encodeURIComponent(payload.domainCode)}`, payload)
      auth.showToast(`已更新行业域 [${payload.domainName}]`, 'success')
    } else {
      await http.post('/iam/domains', payload)
      auth.showToast(`已新建行业域 [${payload.domainName}]`, 'success')
    }
    domainModalOpen.value = false
    await Promise.all([loadDomains(), auth.loadDomainOptions()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '保存行业域失败'), 'danger')
  } finally {
    saving.value = false
  }
}

async function toggleDomainStatus(d: IndustryDomainItem) {
  const nextStatus = d.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await http.put(`/iam/domains/${encodeURIComponent(d.domainCode)}`, {
      domainName: d.domainName,
      description: d.description,
      sortOrder: d.sortOrder,
      status: nextStatus
    })
    auth.showToast(`行业域 [${d.domainName}] 已${nextStatus === 'ACTIVE' ? '启用' : '停用'}`, 'success')
    await Promise.all([loadDomains(), auth.loadDomainOptions()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '更新行业域状态失败'), 'danger')
  }
}

async function confirmDeleteDomain(d: IndustryDomainItem) {
  if (!window.confirm(`确认删除行业域「${d.domainName}（${d.domainCode}）」？`)) return
  try {
    await http.delete(`/iam/domains/${encodeURIComponent(d.domainCode)}`)
    auth.showToast(`已删除行业域 [${d.domainName}]`, 'success')
    await Promise.all([loadDomains(), auth.loadDomainOptions()])
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '删除行业域失败'), 'danger')
  }
}

onMounted(() => {
  reloadAll()
})
</script>
